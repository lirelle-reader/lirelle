package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.ReadingPosition
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.EsperantoId
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.IndesNoiresId
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.PetitPrinceId
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.ReadingRig
import app.tfdn.lirelle.source.audiobookshelf.testing.RecordedOn
import app.tfdn.lirelle.source.audiobookshelf.testing.ebookFileId
import app.tfdn.lirelle.source.audiobookshelf.testing.esperantoId
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.indesNoiresId
import app.tfdn.lirelle.source.audiobookshelf.testing.progressPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.routeAnswer
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * The ebook's place, read from the account's record of the item (`GET api/me/progress/:id`, 404 when there is
 * none), as Audiobookshelf's web reader writes it: an EPUB's CFI, a PDF's page from 1, the progress from 0 to 1.
 */
class AbsReaderPositionTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ReadingRig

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

    private fun position(fileId: FileId) = runBlocking { rig.reader.position(fileId) }

    private fun read(fileId: FileId) = (position(fileId) as ApiResult.Success<ReadingPosition>).value

    @Test
    fun `an EPUB's place is the CFI the web reader wrote, its progress and its date, on both versions`() {
        for (on in RecordedOn.entries) {
            val id = indesNoiresId(on)
            routes.answer(progressPath(id), fixtureBody("progress-indes-noires", on))
            val file = ebookFileId("item-indes-noires-expanded", on)

            val place = read(file)

            assertThat(place.fileId).isEqualTo(file)
            assertThat(place.cfi).isEqualTo("epubcfi(/6/28!/4/2/2/1:0)")
            assertThat(place.page).isNull()
            assertThat(place.percent).isWithin(1e-9).of(44.0)
            val lastUpdate = recordedRecord("progress-indes-noires", on).getValue("lastUpdate").jsonPrimitive.long
            assertThat(place.updatedAt).isEqualTo(Instant.fromEpochMilliseconds(lastUpdate))
        }
    }

    @Test
    fun `a PDF's place is its page from 1 and its progress, on both versions`() {
        for (on in RecordedOn.entries) {
            routes.answer(progressPath(esperantoId(on)), fixtureBody("progress-esperanto", on))

            val place = read(ebookFileId("item-esperanto-expanded", on))

            assertThat(place.cfi).isNull()
            assertThat(place.page).isEqualTo(87)
            assertThat(place.percent).isWithin(1e-9).of(0.2838283828382838 * 100)
        }
    }

    @Test
    fun `a PDF's page the web reader wrote as a number is its page`() {
        routes.answer(progressPath(EsperantoId), fixtureBody("progress-esperanto-web-pdf"))

        val place = read(ebookFileId("item-esperanto-expanded"))

        assertThat(place.page).isEqualTo(89)
        assertThat(place.percent).isWithin(1e-9).of(0.29042904290429045 * 100)
    }

    @Test
    fun `no record, or a record without an ebook place, is a file never opened`() {
        val epub = ebookFileId("item-indes-noires-expanded")
        assertThat(read(epub)).isEqualTo(ReadingPosition(epub, cfi = null, percent = 0.0, updatedAt = null))

        // Listened to, its ebook never opened: `ebookLocation` null, `ebookProgress` 0.
        routes.answer(progressPath(H2g2Id), fixtureBody("progress-h2g2"))
        val h2g2 = ebookFileId("item-h2g2-expanded")
        assertThat(read(h2g2)).isEqualTo(ReadingPosition(h2g2, cfi = null, percent = 0.0, updatedAt = null))
    }

    @Test
    fun `a listening after the ebook was read leaves its place's date as it was`() {
        val progress = ProgressRecord(routes, H2g2Id, recordedRecord("progress-h2g2-ebook"))
        val h2g2 = ebookFileId("item-h2g2-expanded")
        val opened = read(h2g2).updatedAt
        // Seen on the test server: an audio write moves the record's date and leaves the ebook's fields as they were.
        progress.record = recordedRecord("progress-h2g2-audio-between")

        assertThat(read(h2g2).updatedAt).isEqualTo(opened)
    }

    @Test
    fun `a location that is no CFI and no page leaves the percentage alone`() {
        val record = recordedRecord("progress-indes-noires").with("ebookLocation", JsonPrimitive("/6/28!/4/2"))
        routes.answer(progressPath(IndesNoiresId), record.toString())

        val place = read(ebookFileId("item-indes-noires-expanded"))

        assertThat(place.cfi).isNull()
        assertThat(place.page).isNull()
        assertThat(place.percent).isWithin(1e-9).of(44.0)
        assertThat(place.updatedAt).isNotNull()
    }

    @Test
    fun `a finished book read again is at its ebook's place, its own percentage`() {
        val record = recordedRecord("progress-indes-noires").with("isFinished", JsonPrimitive(true))
        routes.answer(progressPath(IndesNoiresId)) { routeAnswer(record.toString()) }

        val place = read(ebookFileId("item-indes-noires-expanded"))

        assertThat(place.cfi).isEqualTo("epubcfi(/6/28!/4/2/2/1:0)")
        assertThat(place.percent).isWithin(1e-9).of(44.0)
    }

    @Test
    fun `an ebook never opened opens at its start, even of a book finished by listening`() {
        // Le Petit Prince, finished by listening: no ebook place in its record.
        routes.answer(progressPath(PetitPrinceId), fixtureBody("progress-petit-prince"))
        val file = ebookFileId("item-petit-prince-expanded")

        assertThat(read(file)).isEqualTo(ReadingPosition(file, cfi = null, percent = 0.0, updatedAt = null))
    }

    @Test
    fun `a book the account may not see, or a file of no item, is not found`() {
        routes.fail(progressPath(IndesNoiresId), 403)
        assertThat((position(ebookFileId("item-indes-noires-expanded")) as ApiResult.Failure).error)
            .isEqualTo(ApiError.NotFound)

        val before = routes.requests().size
        assertThat((position(FileId("no-item")) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
        assertThat(routes.requests()).hasSize(before)
    }
}
