package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.SaveOutcome
import app.tfdn.lirelle.core.library.model.SavedPosition
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.EsperantoId
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.IndesNoiresId
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.ReadingNow
import app.tfdn.lirelle.source.audiobookshelf.testing.ReadingRig
import app.tfdn.lirelle.source.audiobookshelf.testing.RecordedOn
import app.tfdn.lirelle.source.audiobookshelf.testing.answerRecordedAccount
import app.tfdn.lirelle.source.audiobookshelf.testing.ebookFileId
import app.tfdn.lirelle.source.audiobookshelf.testing.h2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.progressPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/** A place of Les Indes noires a little further than lecteur's. */
private const val Cfi = "epubcfi(/6/30!/4/2/1:0)"

/** Where another app put Les Indes noires meanwhile. */
private const val ElsewhereCfi = "epubcfi(/6/36!/4/2/1:0)"

/** When a place sent late was reached: ten minutes before now. */
private val Late: Instant = ReadingNow - 10.minutes

/**
 * The ebook's place is written (`PATCH api/me/progress/:id`, its fields alone) after the record is read. The place
 * the user is at always lands; a place sent late is set aside when the ebook's place moved since this profile saw
 * or wrote it, its location and progress, not its date, which a listening moves too.
 */
class AbsEbookWritesTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ReadingRig
    private val file = ebookFileId("item-indes-noires-expanded")

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        rig = ReadingRig(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun record(
        name: String = "progress-indes-noires",
        itemId: String = IndesNoiresId,
        on: RecordedOn = RecordedOn.Latest,
    ) = ProgressRecord(routes, itemId, recordedRecord(name, on))

    private fun read(fileId: FileId = file) = runBlocking { rig.reader.position(fileId) }

    private fun save(
        cfi: String? = Cfi,
        percent: Double = 47.0,
        editedAt: Instant? = null,
        page: Int? = null,
        fileId: FileId = file,
    ) = runBlocking { rig.reader.savePosition(fileId, cfi, percent, editedAt, page) }

    private fun methods(itemId: String = IndesNoiresId) = routes.requests(progressPath(itemId)).map { it.method }

    private fun saved(at: Long) =
        ApiResult.Success(SavedPosition(SaveOutcome.Saved, Instant.fromEpochMilliseconds(at)))

    private fun lastUpdateOf(record: JsonObject?) = record!!.getValue("lastUpdate").jsonPrimitive.long

    /** What another app did to the record meanwhile: the ebook moved, [minutes] after now. */
    private fun readElsewhere(progress: ProgressRecord, minutes: Long = 1) {
        progress.record = progress.record!!.with("ebookLocation", JsonPrimitive(ElsewhereCfi))
            .with("ebookProgress", JsonPrimitive(0.6))
            .with("lastUpdate", JsonPrimitive((ReadingNow + minutes.minutes).toEpochMilliseconds()))
    }

    @Test
    fun `the place the user is at is read, then written with the ebook's fields alone, dated now`() {
        val progress = record()

        val answer = save()

        assertThat(methods()).containsExactly("GET", "PATCH").inOrder()
        assertThat(progress.writes.single()).isEqualTo(
            JsonObject(
                mapOf(
                    "ebookLocation" to JsonPrimitive(Cfi),
                    "ebookProgress" to JsonPrimitive(0.47),
                    "lastUpdate" to JsonPrimitive(ReadingNow.toEpochMilliseconds()),
                ),
            ),
        )
        assertThat(answer).isEqualTo(saved(ReadingNow.toEpochMilliseconds()))
    }

    @Test
    fun `a PDF's place is its page from 1, as text, and the share of the pages before it`() {
        val progress = record("progress-esperanto", EsperantoId)

        save(cfi = null, percent = 88 * 100.0 / 303, page = 88, fileId = ebookFileId("item-esperanto-expanded"))

        val sent = progress.writes.single()
        assertThat(sent.keys).containsExactly("ebookLocation", "ebookProgress", "lastUpdate")
        assertThat(sent.getValue("ebookLocation")).isEqualTo(JsonPrimitive("88"))
        assertThat(sent.getValue("ebookProgress").jsonPrimitive.double).isWithin(1e-12).of(87.0 / 303)
    }

    @Test
    fun `the screens' readings show the place written without reading the whole progress again`() {
        answerRecordedAccount(routes)
        record()
        runBlocking { rig.browse.progress.readings() }

        save(percent = 47.0)

        val reading = runBlocking { rig.browse.progress.readings() }.of(IndesNoiresId)
        assertThat(reading?.percent).isEqualTo(47)
        assertThat(routes.requests("/api/me")).hasSize(1)
    }

    @Test
    fun `the place the user is at lands over a reading elsewhere, as the reading contract asks`() {
        val progress = record()
        read()
        readElsewhere(progress)

        val answer = save(editedAt = null)

        assertThat(progress.writes).hasSize(1)
        assertThat(answer).isEqualTo(saved(ReadingNow.toEpochMilliseconds()))
    }

    @Test
    fun `a place sent late over a reading elsewhere since it was read is set aside, and nothing is written`() {
        val progress = record()
        read()
        readElsewhere(progress)

        val answer = save(editedAt = Late)

        assertThat(progress.writes).isEmpty()
        val heldAt = Instant.fromEpochMilliseconds(lastUpdateOf(progress.record))
        assertThat(answer).isEqualTo(ApiResult.Success(SavedPosition(SaveOutcome.Superseded, heldAt)))
    }

    @Test
    fun `a place sent late over a reading elsewhere seen after it was made is set aside, and nothing is written`() {
        val progress = record()
        // Opened before the reading offline began.
        rig.now = Late - 5.minutes
        read()
        readElsewhere(progress)
        // Back to the front: the reader reads the other app's place before the outbox sends the late one.
        rig.now = ReadingNow + 2.minutes
        read()

        val answer = save(editedAt = Late)

        assertThat(progress.writes).isEmpty()
        val heldAt = Instant.fromEpochMilliseconds(lastUpdateOf(progress.record))
        assertThat(answer).isEqualTo(ApiResult.Success(SavedPosition(SaveOutcome.Superseded, heldAt)))
    }

    @Test
    fun `a reading still on its way while a place is written does not hide that place`() {
        val progress = record()
        val asked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = AtomicBoolean(true)
        progress.answerRead = { held ->
            if (first.getAndSet(false)) {
                asked.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
            held
        }
        val reading = thread { read() }
        asked.await(5, TimeUnit.SECONDS)
        save(editedAt = null)
        release.countDown()
        reading.join()

        val answer = save(cfi = "epubcfi(/6/32!/4/2/1:0)", percent = 49.0, editedAt = Late)

        assertThat(progress.writes).hasSize(2)
        assertThat(answer).isEqualTo(saved(Late.toEpochMilliseconds()))
    }

    @Test
    fun `a listening on the same book between does not set a late reading aside, on both versions`() {
        // The two versions' items have their own ids: both records stand on the one server.
        for (on in RecordedOn.entries) {
            val h2g2 = ebookFileId("item-h2g2-expanded", on)
            val progress = record("progress-h2g2-ebook", h2g2Id(on), on)
            // Opened before the reading offline began.
            rig.now = Late - 5.minutes
            read(h2g2)
            rig.now = ReadingNow
            // Seen on the test server: an audio write moves `lastUpdate` and leaves the ebook's fields as they were.
            progress.record = recordedRecord("progress-h2g2-audio-between", on)

            val answer = save(editedAt = Late, fileId = h2g2)

            assertWithMessage(on.name).that(progress.writes).hasSize(1)
            assertWithMessage(on.name).that(answer).isEqualTo(saved(Late.toEpochMilliseconds()))
        }
    }

    @Test
    fun `a listening between does not set a late reading aside after a restart either`() {
        val progress = record("progress-h2g2-ebook", H2g2Id)
        val h2g2 = ebookFileId("item-h2g2-expanded")
        rig.now = Late - 5.minutes
        read(h2g2)
        rig.now = ReadingNow
        // The process dies; the outbox sends its place after a listening elsewhere moved the record's date.
        val restarted = rig.restarted()
        progress.record = recordedRecord("progress-h2g2-audio-between")

        val answer = runBlocking { restarted.savePosition(h2g2, Cfi, 47.0, Late, page = null) }

        assertThat(progress.writes).hasSize(1)
        assertThat(answer).isEqualTo(saved(Late.toEpochMilliseconds()))
    }

    @Test
    fun `a place sent late that the record holds already is one of this device's, saved at the record's date`() {
        val progress = record()
        val held = progress.record!!.getValue("ebookLocation").jsonPrimitive.content

        val answer = save(cfi = held, percent = 44.0, editedAt = Late)

        assertThat(progress.writes).isEmpty()
        assertThat(answer).isEqualTo(saved(lastUpdateOf(progress.record)))
    }

    @Test
    fun `a place sent late at the record's location but further on is written, not taken for one held`() {
        // The same CFI, the record at 25 % (another reader's progress), the place sent at 44 %.
        val progress = record()
        progress.record = progress.record!!.with("ebookProgress", JsonPrimitive(0.25))
        val held = progress.record!!.getValue("ebookLocation").jsonPrimitive.content

        val answer = save(cfi = held, percent = 44.0, editedAt = Late)

        assertThat(progress.writes).hasSize(1)
        assertThat(answer).isEqualTo(saved(Late.toEpochMilliseconds()))
    }

    @Test
    fun `a place sent late over a record this profile never saw is set aside by an ebook place dated after it`() {
        val progress = record()
        val lastUpdate = lastUpdateOf(progress.record)

        val before = save(editedAt = Instant.fromEpochMilliseconds(lastUpdate - 60_000))
        assertThat((before as ApiResult.Success).value.outcome).isEqualTo(SaveOutcome.Superseded)
        assertThat(progress.writes).isEmpty()

        val after = save(editedAt = Instant.fromEpochMilliseconds(lastUpdate + 60_000))
        assertThat(after).isEqualTo(saved(lastUpdate + 60_000))
        assertThat(progress.writes).hasSize(1)
    }

    @Test
    fun `a place sent late over the version this profile wrote last is written`() {
        val progress = record()
        save(editedAt = null)

        val answer = save(cfi = "epubcfi(/6/32!/4/2/1:0)", percent = 49.0, editedAt = Late)

        assertThat(progress.writes).hasSize(2)
        assertThat(answer).isEqualTo(saved(Late.toEpochMilliseconds()))
    }

    @Test
    fun `a listening elsewhere that creates the record does not set aside a reading begun before it`() {
        val progress = ProgressRecord(routes, IndesNoiresId, record = null)
        read()
        // Another device's listening creates the record: no ebook place in it, as before.
        progress.record = recordedRecord("progress-indes-noires")
            .with("ebookLocation", JsonNull)
            .with("ebookProgress", JsonPrimitive(0))
            .with("currentTime", JsonPrimitive(120.0))
            .with("lastUpdate", JsonPrimitive(ReadingNow.toEpochMilliseconds()))

        val answer = save(editedAt = Late)

        assertThat(progress.writes).hasSize(1)
        assertThat(answer).isEqualTo(saved(Late.toEpochMilliseconds()))
    }

    @Test
    fun `the first place of a book creates its record, read again for the date the server gave it`() {
        val progress = ProgressRecord(routes, IndesNoiresId, record = null)

        val answer = save()

        assertThat(methods()).containsExactly("GET", "PATCH", "GET").inOrder()
        assertThat(progress.writes).hasSize(1)
        assertThat(answer).isEqualTo(saved(ProgressRecord.CreatedAt))
    }

    @Test
    fun `a record taken and gone before it could be read is neither saved nor set aside`() {
        val progress = ProgressRecord(routes, IndesNoiresId, record = null)
        progress.afterWrite = { null }

        assertThat((save() as ApiResult.Failure).error).isEqualTo(ApiError.Unexpected)
    }

    @Test
    fun `a place with neither a CFI nor a page, or a file of no item, is not found, and nothing is asked`() {
        record()

        assertThat((save(cfi = null) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
        assertThat((save(fileId = FileId("no-item")) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
        assertThat(routes.requests()).isEmpty()
    }

    @Test
    fun `a book the account may not see is not found`() {
        routes.fail(progressPath(IndesNoiresId), 403)

        assertThat((save() as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }
}
