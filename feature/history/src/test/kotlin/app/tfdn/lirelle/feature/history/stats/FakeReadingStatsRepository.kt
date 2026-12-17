package app.tfdn.lirelle.feature.history.stats

import app.tfdn.lirelle.core.history.ReadingStatsRepository
import app.tfdn.lirelle.core.history.model.ActivityCalendar
import app.tfdn.lirelle.core.history.model.ActivityDayDetail
import app.tfdn.lirelle.core.history.model.ActivityOverview
import app.tfdn.lirelle.core.history.model.GenreTimeBreakdown
import app.tfdn.lirelle.core.history.model.YearReview
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlinx.datetime.LocalDate

/** In-memory [ReadingStatsRepository] for unit tests in `feature:history`. */
internal class FakeReadingStatsRepository(
    var supported: Boolean = true,
    var overview: ActivityOverview? = null,
    var calendars: MutableMap<Int, ActivityCalendar> = mutableMapOf(),
    var days: MutableMap<LocalDate, ActivityDayDetail> = mutableMapOf(),
    var genres: GenreTimeBreakdown = GenreTimeBreakdown(totalSeconds = 0, genres = emptyList()),
    var yearReviews: MutableMap<Int, YearReview> = mutableMapOf(),
) : ReadingStatsRepository {

    var overviewError: ApiError? = null
    var calendarError: ApiError? = null
    var dayError: ApiError? = null
    var genreError: ApiError? = null
    var yearReviewError: ApiError? = null

    override suspend fun supportsStats(): Boolean = supported

    override suspend fun activityOverview(): ApiResult<ActivityOverview> {
        overviewError?.let { return ApiResult.Failure(it) }
        return overview?.let { ApiResult.Success(it) } ?: ApiResult.Failure(ApiError.NotFound)
    }

    override suspend fun activityCalendar(year: Int): ApiResult<ActivityCalendar> {
        calendarError?.let { return ApiResult.Failure(it) }
        val cal = calendars[year] ?: overview?.calendar?.takeIf { it.year == year }
        return cal?.let { ApiResult.Success(it) } ?: ApiResult.Failure(ApiError.NotFound)
    }

    override suspend fun activityDay(day: LocalDate): ApiResult<ActivityDayDetail> {
        dayError?.let { return ApiResult.Failure(it) }
        return days[day]?.let { ApiResult.Success(it) } ?: ApiResult.Failure(ApiError.NotFound)
    }

    override suspend fun genreTime(): ApiResult<GenreTimeBreakdown> {
        genreError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(genres)
    }

    override suspend fun yearReview(year: Int): ApiResult<YearReview> {
        yearReviewError?.let { return ApiResult.Failure(it) }
        return yearReviews[year]?.let { ApiResult.Success(it) } ?: ApiResult.Failure(ApiError.NotFound)
    }
}
