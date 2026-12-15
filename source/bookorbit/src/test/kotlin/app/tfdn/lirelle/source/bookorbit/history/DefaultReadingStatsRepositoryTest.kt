package app.tfdn.lirelle.source.bookorbit.history

import app.tfdn.lirelle.core.history.model.GoalPaceStatus
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.network.testing.pathText
import app.tfdn.lirelle.source.bookorbit.network.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class DefaultReadingStatsRepositoryTest {

    private val server = MockWebServer()
    private lateinit var repository: DefaultReadingStatsRepository

    @Before
    fun setUp() {
        server.start()
        val client = OkHttpClient()
        val errors = ErrorMapper(ApiJson)
        val features = ServerFeatures(
            api = ApiProvider(client, ApiJson, AccountApi::class.java),
            errors = errors,
            serverUrl = { server.serverUrl },
        )
        repository = DefaultReadingStatsRepository(
            api = ApiProvider(client, ApiJson, ReadingStatsApi::class.java),
            errors = errors,
            features = features,
            serverUrl = { server.serverUrl },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private suspend fun unlockServer() {
        server.enqueueJson("""{"settings":{}}""")
        assertThat(repository.supportsStats()).isTrue()
        server.takeRequest()
    }

    @Test
    fun `activityOverview parses snapshot, calendar, goal, and rhythm`() = runBlocking {
        unlockServer()
        server.enqueueJson(
            """
            {
              "snapshot": {
                "today": {"totalSeconds": 2520, "readingSeconds": 1800, "listeningSeconds": 720},
                "lastSevenDays": {"totalSeconds": 22500, "readingSeconds": 18000, "listeningSeconds": 4500},
                "previousSevenDays": {"totalSeconds": 19000, "readingSeconds": 15000, "listeningSeconds": 4000},
                "currentStreak": 14,
                "longestStreak": 29,
                "completedBooksYtd": 19
              },
              "calendar": {
                "year": 2026,
                "availableYears": [2025, 2026],
                "days": [
                  {"day": "2026-12-14", "totalSeconds": 1800, "readingSeconds": 1800, "listeningSeconds": 0, "sessionsCount": 2}
                ]
              },
              "goal": {
                "year": 2026,
                "goalBooks": 24,
                "completedBooks": 19,
                "projectedBooks": 19.9,
                "status": "on_pace"
              },
              "rhythm": {
                "weekdays": [{"dayOfWeek": 0, "averageSeconds": 3600, "sessionsCount": 12}],
                "favoriteDayOfWeek": 0,
                "peakHour": 22
              }
            }
            """.trimIndent(),
        )

        val result = repository.activityOverview() as ApiResult.Success
        val overview = result.value

        assertThat(overview.today.totalSeconds).isEqualTo(2520L)
        assertThat(overview.currentStreak).isEqualTo(14)
        assertThat(overview.goal.status).isEqualTo(GoalPaceStatus.OnPace)
        assertThat(overview.calendar.availableYears).containsExactly(2026, 2025).inOrder()
        assertThat(overview.rhythm.peakHour).isEqualTo(22)
        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/user-statistics/activity-overview")
    }

    @Test
    fun `activityCalendar, activityDay, and genreTime hit expected routes`() = runBlocking {
        unlockServer()
        server.enqueueJson("""{"year":2025,"availableYears":[2025,2026],"days":[]}""")
        server.enqueueJson(
            """
            {
              "day": "2026-12-14",
              "totals": {"day":"2026-12-14","totalSeconds":1800,"readingSeconds":1800,"listeningSeconds":0,"sessionsCount":1},
              "sessions": [
                {"id": 9, "bookId": 42, "bookTitle": "Dune", "mediaBucket": "reading", "startedAt": "2026-12-14T21:00:00Z", "durationOnDaySeconds": 1800, "progressDelta": 4.5}
              ]
            }
            """.trimIndent(),
        )
        server.enqueueJson("""{"totalSeconds":3600,"genres":[{"genre":"Sci-Fi","totalSeconds":3600}]}""")

        val cal = repository.activityCalendar(2025) as ApiResult.Success
        val day = repository.activityDay(LocalDate.of(2026, 12, 14)) as ApiResult.Success
        val genres = repository.genreTime() as ApiResult.Success

        assertThat(cal.value.year).isEqualTo(2025)
        assertThat(day.value.sessions.single().bookId).isEqualTo(bookIdOf(42))
        assertThat(genres.value.genres.single().genre).isEqualTo("Sci-Fi")

        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/user-statistics/activity-calendar/2025")
        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/user-statistics/activity-days/2026-12-14")
        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/user-statistics/activity-details/genre-time")
    }

    @Test
    fun `403 APP_ATTEST_REQUIRED locks stats and blocks subsequent requests`() = runBlocking {
        unlockServer()
        server.enqueueJson("""{"statusCode":403,"errorCode":"APP_ATTEST_REQUIRED"}""", code = 403)

        val first = repository.activityOverview()
        val count = server.requestCount
        val second = repository.genreTime()

        assertThat(first).isEqualTo(ApiResult.Failure(ApiError.Unexpected))
        assertThat(second).isEqualTo(ApiResult.Failure(ApiError.Unexpected))
        assertThat(repository.supportsStats()).isFalse()
        assertThat(server.requestCount).isEqualTo(count)
    }
}
