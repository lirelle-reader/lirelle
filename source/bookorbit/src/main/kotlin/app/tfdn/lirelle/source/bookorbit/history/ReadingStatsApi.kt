package app.tfdn.lirelle.source.bookorbit.history

import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityCalendarDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityDayDetailDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityGenreTimeDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ActivityOverviewDto
import app.tfdn.lirelle.source.bookorbit.history.dto.YearReviewResponseDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get

/** BookOrbit reading activity statistics routes. Paths are relative to `<server>/api/v1/`. */
internal class ReadingStatsApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun activityOverview(): ActivityOverviewDto =
        client.get(bookOrbitUrl(serverUrl, "user-statistics", "activity-overview")).bodyOrThrow()

    suspend fun activityCalendar(year: Int): ActivityCalendarDto =
        client.get(bookOrbitUrl(serverUrl, "user-statistics", "activity-calendar", year.toString())).bodyOrThrow()

    suspend fun activityDay(day: String): ActivityDayDetailDto =
        client.get(bookOrbitUrl(serverUrl, "user-statistics", "activity-days", day)).bodyOrThrow()

    suspend fun genreTime(): ActivityGenreTimeDto =
        client.get(bookOrbitUrl(serverUrl, "user-statistics", "activity-details", "genre-time")).bodyOrThrow()

    suspend fun yearReview(year: Int): YearReviewResponseDto =
        client.get(bookOrbitUrl(serverUrl, "mobile", "year-review", year.toString())).bodyOrThrow()
}
