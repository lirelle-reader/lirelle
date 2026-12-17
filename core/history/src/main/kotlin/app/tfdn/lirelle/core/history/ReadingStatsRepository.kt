package app.tfdn.lirelle.core.history

import app.tfdn.lirelle.core.history.model.ActivityCalendar
import app.tfdn.lirelle.core.history.model.ActivityDayDetail
import app.tfdn.lirelle.core.history.model.ActivityOverview
import app.tfdn.lirelle.core.history.model.GenreTimeBreakdown
import app.tfdn.lirelle.core.history.model.YearReview
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlinx.datetime.LocalDate

/** Detailed reading activity statistics backed by the profile's server, when supported. */
interface ReadingStatsRepository {
    /** Whether the connected server currently supports detailed reading statistics routes. */
    suspend fun supportsStats(): Boolean = false

    suspend fun activityOverview(): ApiResult<ActivityOverview>

    suspend fun activityCalendar(year: Int): ApiResult<ActivityCalendar>

    suspend fun activityDay(day: LocalDate): ApiResult<ActivityDayDetail>

    suspend fun genreTime(): ApiResult<GenreTimeBreakdown>

    suspend fun yearReview(year: Int): ApiResult<YearReview>
}

/** Default repository for sources without detailed reading statistics routes. */
object NoOpReadingStatsRepository : ReadingStatsRepository {
    override suspend fun supportsStats(): Boolean = false

    override suspend fun activityOverview(): ApiResult<ActivityOverview> = ApiResult.Failure(ApiError.NotFound)

    override suspend fun activityCalendar(year: Int): ApiResult<ActivityCalendar> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun activityDay(day: LocalDate): ApiResult<ActivityDayDetail> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun genreTime(): ApiResult<GenreTimeBreakdown> = ApiResult.Failure(ApiError.NotFound)

    override suspend fun yearReview(year: Int): ApiResult<YearReview> = ApiResult.Failure(ApiError.NotFound)
}
