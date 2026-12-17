package app.tfdn.lirelle.source.audiobookshelf.history

import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.history.model.HistoryCapabilities
import app.tfdn.lirelle.core.history.model.HistoryPeriod
import app.tfdn.lirelle.core.history.model.ReadOutcome
import app.tfdn.lirelle.core.history.model.ReadPage
import app.tfdn.lirelle.core.history.model.SeriesRef
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.PetitPrinceId
import app.tfdn.lirelle.source.audiobookshelf.testing.RecordedOn
import app.tfdn.lirelle.source.audiobookshelf.testing.bodyText
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedObject
import app.tfdn.lirelle.source.audiobookshelf.testing.routeAnswer
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.libraryServer
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

private const val LifeId = "9d6ddeba-ccc5-49f3-a1cf-ca915681af2e"
private const val BatchPath = "/api/items/batch/get"

/**
 * The History of finished books, from lecteur's records on the test server: Le Petit Prince, then Life, the
 * Universe and Everything, finished a few days apart in November 2026.
 */
class AbsHistoryTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private val cache = ReadRecordCache()

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        answerRecorded()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun answerRecorded(me: String = fixtureBody("me"), on: RecordedOn = RecordedOn.Latest) {
        routes.answer("/api/me", me)
        routes.answer("/api/me/listening-stats", fixtureBody("listening-stats", on))
        routes.answer(BatchPath, fixtureBody("items-batch-finished", on))
    }

    /** The clock of the History under test, which does not move unless the test moves it. */
    private var instant: Instant = Instant.fromEpochMilliseconds(0)

    private fun history() = AbsHistory(libraryServer(server), cache, { TimeZone.of("Europe/Paris") }, { instant })

    /** The History under test, as the screen keeps it for its pages. */
    private val shown by lazy { history() }

    private fun log(
        period: HistoryPeriod = HistoryPeriod(null),
        newestFirst: Boolean = true,
        offset: Int = 0,
        limit: Int = 20,
        outcomes: Set<ReadOutcome> = setOf(ReadOutcome.Completed),
    ): ApiResult<ReadPage> = runBlocking { shown.log(period, outcomes, newestFirst, offset, limit) }

    private fun page(result: ApiResult<ReadPage>) = (result as ApiResult.Success).value

    private fun titles(result: ApiResult<ReadPage>) = page(result).records.map { it.title }

    @Test
    fun `the capabilities are the summary and the durations`() {
        assertThat(history().capabilities).isEqualTo(
            HistoryCapabilities(
                summary = true,
                outcomes = false,
                rating = false,
                marks = false,
                durations = true,
                sessions = false,
                rereads = false,
                pages = false,
            ),
        )
    }

    @Test
    fun `the finished books come newest first, and the other way round when asked`() {
        assertThat(titles(log())).containsExactly("Life, the Universe and Everything", "Le Petit Prince")
            .inOrder()
        assertThat(titles(log(newestFirst = false)))
            .containsExactly("Le Petit Prince", "Life, the Universe and Everything").inOrder()
    }

    @Test
    fun `a row names its book, its days and its listening time`() {
        val row = page(log()).records.last()

        assertThat(row.id).isEqualTo(ReadId(PetitPrinceId))
        assertThat(row.bookId).isEqualTo(BookId(PetitPrinceId))
        assertThat(row.title).isEqualTo("Le Petit Prince")
        assertThat(row.authors).containsExactly("Antoine de Saint-Exupéry")
        assertThat(row.series).isNull()
        assertThat(row.coverUrl).startsWith("${server.url("/")}api/items/$PetitPrinceId/cover?width=400")
        assertThat(row.detailCoverUrl).startsWith("${server.url("/")}api/items/$PetitPrinceId/cover?width=800")
        // 1794056069090 ms and 1793883269090 ms, on Paris' calendar.
        assertThat(row.endedOn).isEqualTo(LocalDate(2026, 11, 7))
        assertThat(row.startedOn).isEqualTo(LocalDate(2026, 11, 5))
        assertThat(row.outcome).isEqualTo(ReadOutcome.Completed)
        assertThat(row.readNumber).isNull()
        assertThat(row.duration).isEqualTo(6522.seconds)
        assertThat(row.sessions).isNull()
        assertThat(row.rating).isNull()
    }

    @Test
    fun `a book in a series is named with its place`() {
        val row = page(log()).records.first()

        assertThat(row.id).isEqualTo(ReadId(LifeId))
        assertThat(row.series).isEqualTo(SeriesRef("Hitchhiker's Guide to the Galaxy", "3"))
        assertThat(row.duration).isEqualTo(18_202_400.milliseconds)
    }

    @Test
    fun `the minimum version answers the same shape`() {
        answerRecorded(fixtureBody("me", RecordedOn.Minimum), RecordedOn.Minimum)

        assertThat(titles(log())).containsExactly("Life, the Universe and Everything", "Le Petit Prince")
            .inOrder()
    }

    @Test
    fun `a record not finished, an episode's and a book the batch leaves out are not rows`() {
        // The podcast episode's record is made finished, Le Petit Prince is the book the batch leaves out.
        routes.answer("/api/me", me { record ->
            val episode = record.getValue("episodeId") != JsonNull
            if (episode) JsonObject(record + ("isFinished" to JsonPrimitive(true))) else record
        })
        routes.answer(BatchPath) {
            val items = recordedObject("items-batch-finished").getValue("libraryItems").jsonArray
            val kept = JsonArray(items.filter { LifeId in it.toString() })
            routeAnswer(JsonObject(mapOf("libraryItems" to kept)).toString())
        }

        val result = log()

        assertThat(titles(result)).containsExactly("Life, the Universe and Everything")
        assertThat(page(result).total).isEqualTo(1)
        val asked = routes.requests(BatchPath).single().bodyText()
        assertThat(asked).doesNotContain("532ee155")
        assertThat(asked).contains(PetitPrinceId)
    }

    /** The recorded `me` with each progress record changed by [change]. */
    private fun me(change: (JsonObject) -> JsonObject): String {
        val me = recordedObject("me")
        val records = me.getValue("mediaProgress").jsonArray.map { change(it.jsonObject) }
        return JsonObject(me + ("mediaProgress" to JsonArray(records))).toString()
    }

    @Test
    fun `a year has only the books finished in it`() {
        val me = fixtureBody("me").replace("1794056069090", "1760000000000")
        answerRecorded(me)

        assertThat(titles(log(HistoryPeriod(2026)))).containsExactly("Life, the Universe and Everything")
        assertThat(titles(log(HistoryPeriod(2025)))).containsExactly("Le Petit Prince")
    }

    @Test
    fun `the next pages take the rows already read, the first reads again`() {
        val first = log(offset = 0, limit = 1)
        val second = log(offset = 1, limit = 1)

        assertThat(titles(first)).containsExactly("Life, the Universe and Everything")
        assertThat(page(first).total).isEqualTo(2)
        assertThat(titles(second)).containsExactly("Le Petit Prince")
        assertThat(routes.requests("/api/me")).hasSize(1)
        instant += 6.seconds
        log(offset = 0, limit = 1)
        assertThat(routes.requests("/api/me")).hasSize(2)
    }

    @Test
    fun `opening the History reads everything once for the summary and the first page asked together`() {
        val (summary, first) = runBlocking(Dispatchers.IO) {
            val summary = async { shown.summary(HistoryPeriod(null)) }
            val first = async { shown.log(HistoryPeriod(null), setOf(ReadOutcome.Completed), true, 0, 20) }
            summary.await() to first.await()
        }

        assertThat(summary).isInstanceOf(ApiResult.Success::class.java)
        assertThat(page(first).total).isEqualTo(2)
        assertThat(routes.requests("/api/me")).hasSize(1)
        assertThat(routes.requests("/api/me/listening-stats")).hasSize(1)
        assertThat(routes.requests(BatchPath)).hasSize(1)
    }

    @Test
    fun `a first page asked within seconds of the summary takes its load, a later one reads again`() {
        runBlocking { shown.summary(HistoryPeriod(2026)) }
        instant += 5.seconds
        log(period = HistoryPeriod(2026))
        assertThat(routes.requests("/api/me")).hasSize(1)

        instant += 6.seconds
        log(period = HistoryPeriod(2026))
        assertThat(routes.requests("/api/me")).hasSize(2)
        assertThat(routes.requests("/api/me/listening-stats")).hasSize(2)
    }

    @Test
    fun `asked without completed reads, nothing is asked`() {
        val result = log(outcomes = setOf(ReadOutcome.Abandoned))

        assertThat(page(result).records).isEmpty()
        assertThat(routes.requests()).isEmpty()
    }

    @Test
    fun `the rows of each page go to the cache`() {
        log()

        assertThat(cache.get(ReadId(LifeId))?.title).isEqualTo("Life, the Universe and Everything")
        assertThat(cache.get(ReadId(PetitPrinceId))?.title).isEqualTo("Le Petit Prince")
    }

    @Test
    fun `books are asked by batches of 50`() {
        val records = (1..60).joinToString(",") {
            val at = 1_794_000_000_000L + it
            """{"libraryItemId":"item-$it","isFinished":true,"finishedAt":$at,"startedAt":null}"""
        }
        routes.answer("/api/me", """{"mediaProgress":[$records],"bookmarks":[]}""")
        routes.answer(BatchPath, """{"libraryItems":[]}""")

        val result = log()

        assertThat(page(result).records).isEmpty()
        val batches = routes.requests(BatchPath).map { Regex("item-\\d+").findAll(it.bodyText()).count() }
        assertThat(batches).containsExactly(50, 10).inOrder()
    }

    @Test
    fun `a refusal is an error and nothing is kept`() {
        routes.fail("/api/me", 403)

        val result = log()

        assertThat((result as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }

    @Test
    fun `a read has no marks and cannot be rated`() = runBlocking {
        val history = history()

        assertThat((history.marks(ReadId(LifeId)) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
        assertThat((history.setRating(ReadId(LifeId), 4f) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }
}
