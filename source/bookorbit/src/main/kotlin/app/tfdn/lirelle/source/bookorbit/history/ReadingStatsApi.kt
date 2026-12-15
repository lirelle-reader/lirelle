package app.tfdn.lirelle.source.bookorbit.history

import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityCalendarDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityDayDetailDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityGenreTimeDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityOverviewDto
import app.tfdn.lirelle.source.bookorbit.history.dto.YearReviewResponseDto
import retrofit2.http.GET
import retrofit2.http.Path

/** BookOrbit reading activity statistics routes. Paths are relative to `<server>/api/v1/`. */
internal interface ReadingStatsApi {
    @GET("user-statistics/activity-overview")
    suspend fun activityOverview(): ActivityOverviewDto

    @GET("user-statistics/activity-calendar/{year}")
    suspend fun activityCalendar(@Path("year") year: Int): ActivityCalendarDto

    @GET("user-statistics/activity-days/{day}")
    suspend fun activityDay(@Path("day") day: String): ActivityDayDetailDto

    @GET("user-statistics/activity-details/genre-time")
    suspend fun genreTime(): ActivityGenreTimeDto

    @GET("mobile/year-review/{year}")
    suspend fun yearReview(@Path("year") year: Int): YearReviewResponseDto
}
