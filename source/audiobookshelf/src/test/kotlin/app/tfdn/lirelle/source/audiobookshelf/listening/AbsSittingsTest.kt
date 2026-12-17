package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ListeningRig
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.bodyText
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedManifest
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

private const val LocalAll = "/api/session/local-all"
private const val SessionId = "6f1e2c1a-3b5d-4a8e-9d0c-1a2b3c4d5e6f"
private val StartedAt: Instant = Instant.parse("2026-11-28T09:30:00Z")
private val EndedAt: Instant = Instant.parse("2026-11-28T09:40:00Z")

/**
 * A listening sitting sent as a local session: the item's data, the device's info without the Android ID, the place
 * the record holds, an end just older than a record written during the sitting (so that the record stays), and the
 * answers the server gives for a known and an unknown item.
 */
class AbsSittingsTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ListeningRig
    private val manifest = recordedManifest()
    private val file = FileId(H2g2Id + ":" + manifest.timeline.tracks[0].ino)
    private val session = ReadingSessionReport(
        sessionId = SessionId,
        startedAt = StartedAt,
        endedAt = EndedAt,
        activeSeconds = 590,
        progressDelta = 3.3,
        endPercent = 5.6,
    )

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        routes.answer(itemPath(H2g2Id), fixtureBody("item-h2g2-expanded"))
        routes.answer(LocalAll, fixtureBody("local-all-success").replace(Recorded, SessionId))
        rig = ListeningRig(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun save(report: ReadingSessionReport = session) =
        runBlocking { rig.audio.saveListeningSession(file, report) }

    private fun sent() = Json.parseToJsonElement(routes.requests(LocalAll).single().bodyText()).jsonObject

    @Test
    fun `a sitting goes as one local session at the place the record holds`() {
        ProgressRecord(routes, H2g2Id, recordedRecord("progress-h2g2").with("currentTime", JsonPrimitive(1000.0)))

        assertThat(save()).isEqualTo(ApiResult.Success(Unit))

        val body = sent()
        assertThat(body.getValue("sessions").jsonArray).hasSize(1)
        val expected = Json.parseToJsonElement(
            """{"id":"$SessionId","libraryItemId":"$H2g2Id","mediaType":"book",
            "displayTitle":"The Hitchhiker's Guide to the Galaxy","displayAuthor":"Douglas Adams",
            "duration":${manifest.timeline.totalMs / 1000.0},"playMethod":3,"mediaPlayer":"Lirelle",
            "startedAt":${StartedAt.toEpochMilliseconds()},"updatedAt":${EndedAt.toEpochMilliseconds()},
            "timeListening":590.0,"currentTime":1000.0}""",
        ).jsonObject
        assertThat(body.getValue("sessions").jsonArray.single().jsonObject).isEqualTo(expected)
    }

    @Test
    fun `the place is the record's own, exactly, whatever the sitting's end`() {
        val odd = 1_234.567
        ProgressRecord(routes, H2g2Id, recordedRecord("progress-h2g2").with("currentTime", JsonPrimitive(odd)))

        save()

        val place = sent().getValue("sessions").jsonArray.single().jsonObject.getValue("currentTime")
        assertThat(place.jsonPrimitive.double).isEqualTo(odd)
    }

    @Test
    fun `over a record written during the sitting it is dated just before the record so the record stays`() {
        val written = (StartedAt + 200.seconds).toEpochMilliseconds()
        ProgressRecord(routes, H2g2Id, recordedRecord("progress-h2g2").with("lastUpdate", JsonPrimitive(written)))

        save()

        val sent = sent().getValue("sessions").jsonArray.single().jsonObject
        assertThat(sent.getValue("updatedAt").jsonPrimitive.long).isEqualTo(written - 1)
        assertThat(sent.getValue("startedAt").jsonPrimitive.long).isEqualTo(StartedAt.toEpochMilliseconds())
    }

    @Test
    fun `over a record written after the sitting it keeps its own end, already older than the record`() {
        val written = (EndedAt + 60.seconds).toEpochMilliseconds()
        ProgressRecord(routes, H2g2Id, recordedRecord("progress-h2g2").with("lastUpdate", JsonPrimitive(written)))

        save()

        val sent = sent().getValue("sessions").jsonArray.single().jsonObject
        assertThat(sent.getValue("updatedAt").jsonPrimitive.long).isEqualTo(EndedAt.toEpochMilliseconds())
    }

    @Test
    fun `over a record written at the sitting's very start it keeps its end, never ending before it began`() {
        ProgressRecord(
            routes,
            H2g2Id,
            recordedRecord("progress-h2g2").with("lastUpdate", JsonPrimitive(StartedAt.toEpochMilliseconds())),
        )

        save()

        val sent = sent().getValue("sessions").jsonArray.single().jsonObject
        assertThat(sent.getValue("updatedAt").jsonPrimitive.long).isEqualTo(EndedAt.toEpochMilliseconds())
    }

    @Test
    fun `a book with no record is placed at the sitting's end percentage of its length`() {
        ProgressRecord(routes, H2g2Id, record = null)

        save()

        val place = sent().getValue("sessions").jsonArray.single().jsonObject.getValue("currentTime")
        assertThat(place.jsonPrimitive.double).isWithin(1e-6).of(0.056 * manifest.timeline.totalMs / 1000.0)
    }

    @Test
    fun `the device is told without an Android id nor an os that the server does not keep`() {
        ProgressRecord(routes, H2g2Id, record = null)

        save()

        assertThat(sent().getValue("deviceInfo").jsonObject.keys).containsExactly(
            "deviceId", "clientName", "clientVersion", "manufacturer", "model", "sdkVersion",
        )
        val info = sent().getValue("deviceInfo").jsonObject
        assertThat(info.getValue("deviceId").jsonPrimitive.content).isEqualTo("lirelle-7")
        assertThat(info.getValue("clientName").jsonPrimitive.content).isEqualTo("Lirelle")
    }

    @Test
    fun `a session the server refused, or did not answer, is an unclear failure`() {
        ProgressRecord(routes, H2g2Id, record = null)
        routes.answer(LocalAll, fixtureBody("local-all-unknown"))
        assertThat((save() as ApiResult.Failure).error).isEqualTo(ApiError.Unexpected)

        routes.answer(LocalAll, """{"results":[]}""")
        assertThat((save() as ApiResult.Failure).error).isEqualTo(ApiError.Unexpected)
    }

    @Test
    fun `an unknown item is not found and no session is asked`() {
        routes.fail(itemPath(H2g2Id), 404)

        assertThat((save() as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
        assertThat(routes.requests(LocalAll)).isEmpty()
    }

    @Test
    fun `a file id that is not an audio file of this source is not found and nothing is asked`() {
        val result = runBlocking { rig.audio.saveListeningSession(FileId("not-an-audio-file"), session) }

        assertThat((result as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
        assertThat(routes.requests()).isEmpty()
    }

    @Test
    fun `the same sitting sent again, longer, carries the same id`() {
        ProgressRecord(routes, H2g2Id, record = null)

        save()
        save(session.copy(endedAt = EndedAt + 300.seconds, activeSeconds = 890))

        val ids = routes.requests(LocalAll).map {
            Json.parseToJsonElement(it.bodyText()).jsonObject.getValue("sessions").jsonArray.single().jsonObject
                .getValue("id").jsonPrimitive.content
        }
        assertThat(ids).containsExactly(SessionId, SessionId)
    }

    private companion object {
        /** The id in the recorded answer. */
        const val Recorded = "b7d0507d-3f9d-4a98-9bc1-4a55418648ed"
    }
}
