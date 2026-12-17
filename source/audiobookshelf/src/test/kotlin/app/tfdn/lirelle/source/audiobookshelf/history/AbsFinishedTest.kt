package app.tfdn.lirelle.source.audiobookshelf.history

import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.history.model.HistoryPeriod
import app.tfdn.lirelle.core.history.model.ReadingSummary
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.libraryServer
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The History's summary: the finished books and the statistics' days, all time and by year. */
class AbsFinishedTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        routes.answer("/api/me", fixtureBody("me"))
        routes.answer("/api/me/listening-stats", fixtureBody("listening-stats"))
        routes.answer("/api/items/batch/get", fixtureBody("items-batch-finished"))
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun summary(period: HistoryPeriod): ReadingSummary {
        val history = AbsHistory(libraryServer(server), ReadRecordCache(), zone = { TimeZone.of("Europe/Paris") })
        return (runBlocking { history.summary(period) } as ApiResult.Success).value
    }

    @Test
    fun `all time counts the finished books and the days listened`() {
        val summary = summary(HistoryPeriod(null))

        assertThat(summary.years).containsExactly(2026)
        assertThat(summary.totals.reads).isEqualTo(2)
        assertThat(summary.totals.books).isEqualTo(2)
        assertThat(summary.totals.pages).isEqualTo(0)
        assertThat(summary.totals.daysRead).isEqualTo(11)
        assertThat(summary.totals.duration).isEqualTo(43_447_200.milliseconds)
        assertThat(summary.totals.averageRating).isNull()
        assertThat(summary.goal).isNull()
        assertThat(summary.records).isEmpty()
    }

    @Test
    fun `a year counts what happened in it, and the years come newest first`() {
        routes.answer("/api/me", fixtureBody("me").replace("1794056069090", "1760000000000"))
        routes.answer(
            "/api/me/listening-stats",
            fixtureBody("listening-stats").replace("\"2026-11-06\"", "\"2025-11-06\""),
        )

        val all = summary(HistoryPeriod(null))
        val year = summary(HistoryPeriod(2026))

        assertThat(all.years).containsExactly(2026, 2025).inOrder()
        assertThat(year.totals.reads).isEqualTo(1)
        assertThat(year.totals.daysRead).isEqualTo(10)
        assertThat(year.totals.duration).isLessThan(all.totals.duration)
        assertThat(summary(HistoryPeriod(2025)).totals.daysRead).isEqualTo(1)
    }
}
