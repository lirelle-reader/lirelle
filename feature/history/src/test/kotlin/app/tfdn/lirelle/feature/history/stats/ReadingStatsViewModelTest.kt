package app.tfdn.lirelle.feature.history.stats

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
import app.tfdn.lirelle.core.history.model.YearReviewPrevious
import app.tfdn.lirelle.core.history.model.YearReviewTotals
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.network.ApiError
import com.google.common.truth.Truth.assertThat
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingStatsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val sampleDay = LocalDate(2026, 12, 14)
    private val sampleOverview = ActivityOverview(
        today = DurationBreakdown(totalSeconds = 2520, readingSeconds = 1800, listeningSeconds = 720),
        lastSevenDays = DurationBreakdown(totalSeconds = 22500, readingSeconds = 18000, listeningSeconds = 4500),
        previousSevenDays = DurationBreakdown(totalSeconds = 19000, readingSeconds = 15000, listeningSeconds = 4000),
        currentStreak = 14,
        longestStreak = 29,
        completedBooksYtd = 19,
        calendar = ActivityCalendar(
            year = 2026,
            availableYears = listOf(2026, 2025),
            days = listOf(ActivityDayPoint(sampleDay, 1800, 1800, 0, 2)),
        ),
        goal = ActivityGoal(
            year = 2026,
            goalBooks = 24,
            completedBooks = 19,
            projectedBooks = 20,
            status = GoalPaceStatus.OnPace,
        ),
        rhythm = ActivityRhythm(
            weekdays = listOf(WeekdayRhythm(dayOfWeek = 0, averageSeconds = 3600, sessionsCount = 12)),
            favoriteDayOfWeek = 0,
            peakHour = 22,
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `unsupported server keeps stats hidden`() = runTest(dispatcher) {
        val repo = FakeReadingStatsRepository(supported = false, overview = sampleOverview)
        val vm = ReadingStatsViewModel(repo)
        advanceUntilIdle()

        assertThat(vm.state.value.supported).isFalse()
        assertThat(vm.state.value.overview).isNull()
    }

    @Test
    fun `selecting stats tab loads overview, genres, calendar year switch, and day modal`() = runTest(dispatcher) {
        val cal2025 = ActivityCalendar(year = 2025, availableYears = listOf(2026, 2025), days = emptyList())
        val dayDetail = ActivityDayDetail(
            day = sampleDay,
            totalSeconds = 1800,
            readingSeconds = 1800,
            listeningSeconds = 0,
            sessionsCount = 1,
            sessions = listOf(DaySessionItem(1L, BookId("bo:42"), "Dune", false, null, 1800, 5.0)),
        )
        val repo = FakeReadingStatsRepository(
            supported = true,
            overview = sampleOverview,
            calendars = mutableMapOf(2025 to cal2025),
            days = mutableMapOf(sampleDay to dayDetail),
            genres = GenreTimeBreakdown(3600, listOf(GenreTimeItem("Science-fiction", 3600))),
        )
        val vm = ReadingStatsViewModel(repo)
        advanceUntilIdle()

        assertThat(vm.state.value.supported).isTrue()
        assertThat(vm.state.value.overview).isNull()

        vm.selectTab(HistoryTab.Stats)
        advanceUntilIdle()
        assertThat(vm.state.value.overview).isEqualTo(sampleOverview)
        assertThat(vm.state.value.genres?.genres?.single()?.genre).isEqualTo("Science-fiction")

        vm.selectCalendarYear(2025)
        advanceUntilIdle()
        assertThat(vm.state.value.calendar?.year).isEqualTo(2025)

        vm.openDay(sampleDay)
        advanceUntilIdle()
        assertThat(vm.state.value.dayModal?.detail?.sessions?.single()?.bookTitle).isEqualTo("Dune")

        vm.closeDay()
        assertThat(vm.state.value.dayModal).isNull()
    }

    @Test
    fun `runtime attestation lock hides stats cleanly`() = runTest(dispatcher) {
        val repo = FakeReadingStatsRepository(supported = true, overview = sampleOverview)
        val vm = ReadingStatsViewModel(repo)
        advanceUntilIdle()

        repo.overviewError = ApiError.Unexpected
        repo.supported = false
        vm.selectTab(HistoryTab.Stats)
        advanceUntilIdle()

        assertThat(vm.state.value.supported).isFalse()
    }

    @Test
    fun `genre failure sets genresError and retryGenres recovers`() = runTest(dispatcher) {
        val repo = FakeReadingStatsRepository(
            supported = true,
            overview = sampleOverview,
            genres = GenreTimeBreakdown(3600, listOf(GenreTimeItem("Science-fiction", 3600))),
        )
        repo.genreError = ApiError.Unexpected
        val vm = ReadingStatsViewModel(repo)
        advanceUntilIdle()

        vm.selectTab(HistoryTab.Stats)
        advanceUntilIdle()
        assertThat(vm.state.value.overview).isEqualTo(sampleOverview)
        assertThat(vm.state.value.genresError).isTrue()

        repo.genreError = null
        vm.retryGenres()
        advanceUntilIdle()
        assertThat(vm.state.value.genresError).isFalse()
        assertThat(vm.state.value.genres?.genres?.single()?.genre).isEqualTo("Science-fiction")
    }

    @Test
    fun `reprobeSupport recovers after transient initial false probe`() = runTest(dispatcher) {
        val repo = FakeReadingStatsRepository(supported = false, overview = sampleOverview)
        val vm = ReadingStatsViewModel(repo)
        advanceUntilIdle()
        assertThat(vm.state.value.supported).isFalse()

        repo.supported = true
        vm.reprobeSupport()
        advanceUntilIdle()
        assertThat(vm.state.value.supported).isTrue()
    }

    @Test
    fun `selecting year review tab loads review, switches year, and retries on failure`() = runTest(dispatcher) {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val currentYear = today.year
        val prevYear = currentYear - 1
        val emptyTotals = YearReviewTotals(19, 20, 1, 5200, 36000, 30000, 6000, 114, 700, 25, 10, 4)
        val reviewCurrent = YearReview(
            year = currentYear,
            partial = true,
            throughDay = today,
            totals = emptyTotals,
            previousYear = YearReviewPrevious(prevYear, 12, 24000),
            months = emptyList(),
            busiestMonth = 11,
            busiestWeekday = 0,
            busiestHour = 22,
            longestStreak = null,
            topBooks = emptyList(),
            topGenres = emptyList(),
            topAuthors = emptyList(),
            highlight = null,
            personalityCode = "night-owl",
        )
        val reviewPrev = reviewCurrent.copy(year = prevYear, partial = false, previousYear = null)
        val repo = FakeReadingStatsRepository(
            supported = true,
            yearReviews = mutableMapOf(currentYear to reviewCurrent, prevYear to reviewPrev),
        )
        repo.yearReviewError = ApiError.Unexpected
        val vm = ReadingStatsViewModel(repo)
        advanceUntilIdle()

        vm.selectTab(HistoryTab.YearReview)
        advanceUntilIdle()
        assertThat(vm.state.value.reviewError).isTrue()

        repo.yearReviewError = null
        vm.retryYearReview()
        advanceUntilIdle()
        assertThat(vm.state.value.reviewError).isFalse()
        assertThat(vm.state.value.yearReview?.year).isEqualTo(currentYear)
        assertThat(vm.state.value.reviewAvailableYears).containsAtLeast(currentYear, prevYear)

        vm.selectReviewYear(prevYear)
        advanceUntilIdle()
        assertThat(vm.state.value.yearReview?.year).isEqualTo(prevYear)

        repo.yearReviewError = ApiError.Unexpected
        vm.selectReviewYear(currentYear)
        advanceUntilIdle()
        assertThat(vm.state.value.reviewError).isTrue()
        assertThat(vm.state.value.yearReview).isNull()
    }
}
