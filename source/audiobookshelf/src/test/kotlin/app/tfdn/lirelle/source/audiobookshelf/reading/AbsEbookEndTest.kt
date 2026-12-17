package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.EsperantoId
import app.tfdn.lirelle.source.audiobookshelf.testing.IndesNoiresId
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.ReadingRig
import app.tfdn.lirelle.source.audiobookshelf.testing.answerRecordedAccount
import app.tfdn.lirelle.source.audiobookshelf.testing.ebookFileId
import app.tfdn.lirelle.source.audiobookshelf.testing.progressPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * The end of the book marks it finished on the server, as Lirelle's other sources do (Audiobookshelf's web reader
 * never does); read again later, the book stays finished, as Audiobookshelf's web reader leaves it.
 */
class AbsEbookEndTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ReadingRig
    private val file = ebookFileId("item-indes-noires-expanded")

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        answerRecordedAccount(routes)
        rig = ReadingRig(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun record(finished: Boolean = false) = ProgressRecord(
        routes,
        IndesNoiresId,
        recordedRecord("progress-indes-noires").with("isFinished", JsonPrimitive(finished)),
    )

    private fun save(percent: Double, cfi: String = "epubcfi(/6/40!/4/2/1:0)") =
        runBlocking { rig.reader.savePosition(file, cfi, percent, editedAt = null, page = null) }

    private fun methods() = routes.requests(progressPath(IndesNoiresId)).map { it.method }

    private fun state() = runBlocking { rig.browse.progress.readings() }.state(IndesNoiresId)

    @Test
    fun `the end of the book is sent with the finished mark, and the record read again`() {
        val progress = record()
        runBlocking { rig.browse.progress.readings() }

        val answer = save(percent = 100.0)

        assertThat(answer).isInstanceOf(ApiResult.Success::class.java)
        val sent = progress.writes.single()
        assertThat(sent.getValue("isFinished")).isEqualTo(JsonPrimitive(true))
        assertThat(sent.getValue("ebookProgress").jsonPrimitive.double).isEqualTo(1.0)
        assertThat(methods()).containsExactly("GET", "PATCH", "GET").inOrder()
        assertThat(state()).isEqualTo(ReadState.Read)
    }

    @Test
    fun `a late end at the place a record holds without the mark is written, with the mark`() {
        // Another reader left the last page without marking the book finished.
        val progress = record()
        progress.record = progress.record!!.with("ebookLocation", JsonPrimitive("epubcfi(/6/40!/4/2/1:0)"))
            .with("ebookProgress", JsonPrimitive(1.0))
        val late = Instant.fromEpochMilliseconds(progress.record!!.getValue("lastUpdate").jsonPrimitive.long) +
            60.seconds
        runBlocking { rig.browse.progress.readings() }

        runBlocking { rig.reader.savePosition(file, "epubcfi(/6/40!/4/2/1:0)", 100.0, editedAt = late, page = null) }

        assertThat(progress.writes.single().getValue("isFinished")).isEqualTo(JsonPrimitive(true))
        assertThat(state()).isEqualTo(ReadState.Read)
    }

    @Test
    fun `a PDF's end is its last page, marked finished`() {
        val progress = ProgressRecord(routes, EsperantoId, recordedRecord("progress-esperanto"))

        runBlocking {
            rig.reader.savePosition(ebookFileId("item-esperanto-expanded"), null, 100.0, null, page = 303)
        }

        val sent = progress.writes.single()
        assertThat(sent.getValue("ebookLocation")).isEqualTo(JsonPrimitive("303"))
        assertThat(sent.getValue("ebookProgress").jsonPrimitive.double).isWithin(1e-12).of(302.0 / 303)
        assertThat(sent.getValue("isFinished")).isEqualTo(JsonPrimitive(true))
    }

    @Test
    fun `the end again of a book finished already is written without the mark`() {
        val progress = record(finished = true)

        save(percent = 100.0)

        assertThat(progress.writes.single().keys).containsExactly("ebookLocation", "ebookProgress", "lastUpdate")
    }

    @Test
    fun `a place short of the end of a finished book keeps it finished, as Audiobookshelf's web reader does`() {
        val progress = record(finished = true)
        runBlocking { rig.browse.progress.readings() }

        save(percent = 5.0, cfi = "epubcfi(/6/8!/4/2/1:0)")

        // Re-reading a finished book never clears its mark: only the ebook's fields are written, and the server
        // changes nothing else of the record, so it is not read again.
        assertThat(progress.writes.single().keys).containsExactly("ebookLocation", "ebookProgress", "lastUpdate")
        assertThat(progress.record!!.getValue("isFinished")).isEqualTo(JsonPrimitive(true))
        assertThat(progress.record!!.getValue("ebookLocation")).isEqualTo(JsonPrimitive("epubcfi(/6/8!/4/2/1:0)"))
        assertThat(methods()).containsExactly("GET", "PATCH").inOrder()
        assertThat(state()).isEqualTo(ReadState.Read)
    }
}
