package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.library.model.NarrationPlace
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.IndesNoiresId
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ReadingRig
import app.tfdn.lirelle.source.audiobookshelf.testing.ebookFileId
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

private val NotFound = ApiResult.Failure(ApiError.NotFound)

/**
 * What Audiobookshelf keeps none of for an ebook: a reading session is accepted and dropped, as the server keeps no
 * trace of reading; no narration, no finished reading to rate. The server is asked nothing.
 */
class AbsReaderTest {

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

    @Test
    fun `a reading session is accepted and dropped`() = runBlocking {
        val session = ReadingSessionReport(
            sessionId = "s_1",
            startedAt = Instant.parse("2026-11-29T20:00:00Z"),
            endedAt = Instant.parse("2026-11-29T20:30:00Z"),
            activeSeconds = 1800,
            progressDelta = 4.0,
            endPercent = 12.0,
        )

        assertThat(rig.reader.saveSession(file, session)).isEqualTo(ApiResult.Success(Unit))
        assertThat(routes.requests()).isEmpty()
    }

    @Test
    fun `no narration, no finished reading, no rating`() = runBlocking {
        val book = BookId(IndesNoiresId)

        assertThat(rig.reader.saveNarration(file, NarrationPlace(1.0, "a.xhtml#p1", 0), 10.0)).isEqualTo(NotFound)
        assertThat(rig.reader.finishedReading(book)).isEqualTo(ApiResult.Success(null))
        assertThat(rig.reader.rate(ReadId(IndesNoiresId), 4f)).isEqualTo(NotFound)
        assertThat(routes.requests()).isEmpty()
    }
}
