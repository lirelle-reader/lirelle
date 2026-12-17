package app.tfdn.lirelle.source.bookorbit.history

import app.tfdn.lirelle.core.history.ReadingStatsRepository
import app.tfdn.lirelle.core.history.model.ActivityCalendar
import app.tfdn.lirelle.core.history.model.ActivityDayDetail
import app.tfdn.lirelle.core.history.model.ActivityDayPoint
import app.tfdn.lirelle.core.history.model.ActivityGoal
import app.tfdn.lirelle.core.history.model.ActivityOverview
import app.tfdn.lirelle.core.history.model.ActivityRhythm
import app.tfdn.lirelle.core.history.model.DaySessionItem
import app.tfdn.lirelle.core.history.model.DurationBreakdown
import app.tfdn.lirelle.core.history.model.GenreTimeBreakdown
import app.tfdn.lirelle.core.history.model.GenreTimeItem
import app.tfdn.lirelle.core.history.model.GoalPaceStatus
import app.tfdn.lirelle.core.history.model.WeekdayRhythm
import app.tfdn.lirelle.core.history.model.YearReview
import app.tfdn.lirelle.core.history.model.YearReviewAuthorEntry
import app.tfdn.lirelle.core.history.model.YearReviewBookEntry
import app.tfdn.lirelle.core.history.model.YearReviewGenreEntry
import app.tfdn.lirelle.core.history.model.YearReviewHighlight
import app.tfdn.lirelle.core.history.model.YearReviewMonth
import app.tfdn.lirelle.core.history.model.YearReviewPrevious
import app.tfdn.lirelle.core.history.model.YearReviewStreak
import app.tfdn.lirelle.core.history.model.YearReviewTotals
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityCalendarDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityDayDetailDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityDayPointDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityGenreTimeDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityOverviewDto
import app.tfdn.lirelle.source.bookorbit.history.dto.DurationBreakdownDto
import app.tfdn.lirelle.source.bookorbit.history.dto.YearReviewResponseDto
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

@Suppress("TooManyFunctions")
internal class DefaultReadingStatsRepository(
    private val api: ApiProvider<ReadingStatsApi>,
    private val errors: ErrorMapper,
    private val features: ServerFeatures,
    private val serverUrl: () -> String?,
) : ReadingStatsRepository {

    override suspend fun supportsStats(): Boolean = features.supportsAttestedRoutes()

    override suspend fun activityOverview(): ApiResult<ActivityOverview> = call { remote ->
        toOverview(remote.activityOverview())
    }

    override suspend fun activityCalendar(year: Int): ApiResult<ActivityCalendar> = call { remote ->
        toCalendar(remote.activityCalendar(year))
    }

    override suspend fun activityDay(day: LocalDate): ApiResult<ActivityDayDetail> = call { remote ->
        toDayDetail(remote.activityDay(day.toString()))
    }

    override suspend fun genreTime(): ApiResult<GenreTimeBreakdown> = call { remote ->
        toGenreTime(remote.genreTime())
    }

    override suspend fun yearReview(year: Int): ApiResult<YearReview> = call { remote ->
        toYearReview(remote.yearReview(year))
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> call(block: suspend (ReadingStatsApi) -> T): ApiResult<T> {
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        if (!features.supportsAttestedRoutes()) return ApiResult.Failure(ApiError.Unexpected)
        return errors.call(CallKind.Authenticated) {
            try {
                block(remote)
            } catch (throwable: Exception) {
                if (errors.isAttestationRefused(throwable)) {
                    features.markAttestedRoutesLocked()
                }
                throw throwable
            }
        }
    }

    private fun toOverview(dto: ActivityOverviewDto): ActivityOverview = ActivityOverview(
        today = dto.snapshot.today.toModel(),
        lastSevenDays = dto.snapshot.lastSevenDays.toModel(),
        previousSevenDays = dto.snapshot.previousSevenDays.toModel(),
        currentStreak = dto.snapshot.currentStreak,
        longestStreak = dto.snapshot.longestStreak,
        completedBooksYtd = dto.snapshot.completedBooksYtd,
        calendar = toCalendar(dto.calendar),
        goal = ActivityGoal(
            year = dto.goal.year,
            goalBooks = dto.goal.goalBooks,
            completedBooks = dto.goal.completedBooks,
            projectedBooks = dto.goal.projectedBooks.roundToInt(),
            status = when (dto.goal.status) {
                "ahead" -> GoalPaceStatus.Ahead
                "on_pace" -> GoalPaceStatus.OnPace
                "behind" -> GoalPaceStatus.Behind
                else -> null
            },
        ),
        rhythm = ActivityRhythm(
            weekdays = dto.rhythm.weekdays.map {
                WeekdayRhythm(
                    dayOfWeek = it.dayOfWeek,
                    averageSeconds = it.averageSeconds.roundToLong().coerceAtLeast(0L),
                    sessionsCount = it.sessionsCount,
                )
            },
            favoriteDayOfWeek = dto.rhythm.favoriteDayOfWeek,
            peakHour = dto.rhythm.peakHour,
        ),
    )

    private fun toCalendar(dto: ActivityCalendarDto): ActivityCalendar = ActivityCalendar(
        year = dto.year,
        availableYears = dto.availableYears.sortedDescending(),
        days = dto.days.mapNotNull(::toDayPoint),
    )

    private fun toDayDetail(dto: ActivityDayDetailDto): ActivityDayDetail = ActivityDayDetail(
        day = parseDate(dto.day) ?: Clock.System.todayIn(TimeZone.currentSystemDefault()),
        totalSeconds = dto.totals.totalSeconds.roundToLong().coerceAtLeast(0L),
        readingSeconds = dto.totals.readingSeconds.roundToLong().coerceAtLeast(0L),
        listeningSeconds = dto.totals.listeningSeconds.roundToLong().coerceAtLeast(0L),
        sessionsCount = dto.totals.sessionsCount,
        sessions = dto.sessions.map { s ->
            DaySessionItem(
                id = s.id,
                bookId = bookIdOf(s.bookId),
                bookTitle = s.bookTitle,
                isListening = s.mediaBucket == "listening",
                startedAt = s.startedAt?.let(::parseInstant),
                durationSeconds = s.durationOnDaySeconds.roundToLong().coerceAtLeast(0L),
                progressDelta = s.progressDelta,
            )
        },
    )

    private fun toGenreTime(dto: ActivityGenreTimeDto): GenreTimeBreakdown = GenreTimeBreakdown(
        totalSeconds = dto.totalSeconds.roundToLong().coerceAtLeast(0L),
        genres = dto.genres
            .map { GenreTimeItem(genre = it.genre, totalSeconds = it.totalSeconds.roundToLong().coerceAtLeast(0L)) }
            .filter { it.totalSeconds > 0L },
    )

    private fun toYearReview(dto: YearReviewResponseDto): YearReview = YearReview(
        year = dto.year,
        partial = dto.partial,
        throughDay = dto.throughDay?.let(::parseDate),
        totals = dto.totals.toModel(),
        previousYear = dto.previousYear?.let { prev ->
            YearReviewPrevious(prev.year, prev.booksFinished, prev.totalSeconds.roundToLong().coerceAtLeast(0L))
        },
        months = dto.months.map { m ->
            YearReviewMonth(
                month = m.month,
                totalSeconds = m.seconds.roundToLong().coerceAtLeast(0L),
                readingSeconds = m.readingSeconds.roundToLong().coerceAtLeast(0L),
                listeningSeconds = m.listeningSeconds.roundToLong().coerceAtLeast(0L),
                booksFinished = m.booksFinished,
            )
        },
        busiestMonth = dto.busiestMonth,
        busiestWeekday = dto.busiestWeekday,
        busiestHour = dto.busiestHour,
        longestStreak = dto.longestStreak?.takeIf { it.days > 0 }?.let { streak ->
            YearReviewStreak(streak.days, streak.startDay?.let(::parseDate), streak.endDay?.let(::parseDate))
        },
        topBooks = dto.topBooks.map { b ->
            YearReviewBookEntry(
                bookId = b.bookId?.let(::bookIdOf),
                title = b.title,
                authors = b.authors,
                totalSeconds = b.seconds.roundToLong().coerceAtLeast(0L),
            )
        },
        topGenres = dto.topGenres
            .map { g -> YearReviewGenreEntry(g.name, g.seconds.roundToLong().coerceAtLeast(0L), g.books) }
            .filter { it.totalSeconds > 0L },
        topAuthors = dto.topAuthors
            .map { a -> YearReviewAuthorEntry(a.name, a.seconds.roundToLong().coerceAtLeast(0L), a.books) }
            .filter { it.name.isNotBlank() && it.totalSeconds > 0L },
        highlight = dto.highlight?.let { h ->
            YearReviewHighlight(h.text, h.note, h.chapterTitle, h.book?.title, h.book?.authors.orEmpty())
        },
        personalityCode = dto.personality?.code,
    )

    private fun app.tfdn.lirelle.source.bookorbit.history.dto.YearReviewTotalsDto.toModel(): YearReviewTotals =
        YearReviewTotals(
            booksFinished = booksFinished,
            reads = reads,
            rereads = rereads,
            pages = pages,
            totalSeconds = totalSeconds.roundToLong().coerceAtLeast(0L),
            readingSeconds = readingSeconds.roundToLong().coerceAtLeast(0L),
            listeningSeconds = listeningSeconds.roundToLong().coerceAtLeast(0L),
            activeDays = activeDays,
            sessions = sessions,
            booksOpened = booksOpened,
            highlights = highlights,
            notes = notes,
        )

    private fun toDayPoint(dto: ActivityDayPointDto): ActivityDayPoint? {
        val date = parseDate(dto.day) ?: return null
        return ActivityDayPoint(
            day = date,
            totalSeconds = dto.totalSeconds.roundToLong().coerceAtLeast(0L),
            readingSeconds = dto.readingSeconds.roundToLong().coerceAtLeast(0L),
            listeningSeconds = dto.listeningSeconds.roundToLong().coerceAtLeast(0L),
            sessionsCount = dto.sessionsCount,
        )
    }

    private fun DurationBreakdownDto.toModel(): DurationBreakdown = DurationBreakdown(
        totalSeconds = totalSeconds.roundToLong().coerceAtLeast(0L),
        readingSeconds = readingSeconds.roundToLong().coerceAtLeast(0L),
        listeningSeconds = listeningSeconds.roundToLong().coerceAtLeast(0L),
    )
}

private fun parseDate(raw: String): LocalDate? = try {
    LocalDate.parse(raw)
} catch (_: IllegalArgumentException) {
    null
}

private fun parseInstant(raw: String): Instant? = try {
    Instant.parse(raw)
} catch (_: IllegalArgumentException) {
    null
}
