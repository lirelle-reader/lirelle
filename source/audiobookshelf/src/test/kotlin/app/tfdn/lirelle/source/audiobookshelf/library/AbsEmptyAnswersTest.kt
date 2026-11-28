package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.comics.PageSink
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.comics.NoAbsPages
import app.tfdn.lirelle.source.audiobookshelf.downloads.AbsDownloadRefusals
import app.tfdn.lirelle.source.audiobookshelf.downloads.NoAbsDownloadLocations
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

/** Audiobookshelf's ids are UUIDs: the tests' look like them. */
private val Book = BookId("li_8f2a")
private val File = FileId("ino_4c1d")
private val NotFound = ApiResult.Failure(ApiError.NotFound)
private val Nothing = ApiResult.Success(emptyList<Any>())

/**
 * Until its books are read (#69), an Audiobookshelf profile's server has nothing to read: everything asked for by its
 * id is not found, every write is refused but the reading sessions, which are accepted and dropped, nothing is served
 * — and nothing is asked of the server.
 */
class AbsEmptyAnswersTest {

    @Test
    fun `no file is read, no place is kept and none is saved`() = runBlocking {
        val reader = EmptyAbsReader()

        assertThat(reader.fileUrl(File, audioless = false)).isNull()
        assertThat(reader.position(File)).isEqualTo(NotFound)
        assertThat(reader.savePosition(File, cfi = null, percent = 50.0, page = 3)).isEqualTo(NotFound)
        assertThat(reader.finishedReading(Book)).isEqualTo(ApiResult.Success(null))
        assertThat(reader.nextVolume(SeriesId("ser_1"), Book)).isEqualTo(ApiResult.Success(null))
        assertThat(reader.download(File, audioless = false, ByteArrayOutputStream()) {}).isEqualTo(NotFound)
    }

    @Test
    fun `a reading session is accepted and dropped, as the server keeps no trace of reading`() = runBlocking {
        val session = ReadingSessionReport(
            sessionId = "s_1",
            startedAt = Instant.parse("2026-11-28T20:00:00Z"),
            endedAt = Instant.parse("2026-11-28T20:30:00Z"),
            activeSeconds = 1800,
            progressDelta = 4.0,
            endPercent = 12.0,
        )

        assertThat(EmptyAbsReader().saveSession(File, session)).isEqualTo(ApiResult.Success(Unit))
    }

    @Test
    fun `no page and no marks are served`() = runBlocking {
        assertThat(EmptyAbsMarks().bookmarks(Book, File)).isEqualTo(Nothing)
        assertThat(EmptyAbsMarks().highlights(Book, File)).isEqualTo(Nothing)
        assertThat(EmptyAbsMarks().addBookmark(Book, File, "cfi", "title")).isEqualTo(NotFound)
        assertThat(EmptyAbsReadAlong().trackUrl(Book, File, "a.mp3")).isNull()
        assertThat(NoAbsPages().servesByPages(PagedKind.Comic)).isFalse()
        assertThat(NoAbsPages().pageUrl(PagedKind.Comic, File, 0)).isNull()
        assertThat(NoAbsPages().pageCount(PagedKind.Comic, File)).isEqualTo(NotFound)
        assertThat(NoAbsPages().page(PagedKind.Comic, File, 0, PageSink { ByteArrayOutputStream() }))
            .isEqualTo(NotFound)
        assertThat(NoAbsDownloadLocations().url(Book, FileSource.Whole(File))).isNull()
    }

    @Test
    fun `a refusal of a file is read from its status`() {
        val refusals = AbsDownloadRefusals()

        assertThat(refusals.refusal(response(404))).isEqualTo(ApiError.NotFound)
        assertThat(refusals.refusal(response(503))).isEqualTo(ApiError.ServerFailed)
        assertThat(refusals.refusal(response(429))).isEqualTo(ApiError.TooManyAttempts)
        assertThat(refusals.refusal(response(401))).isEqualTo(ApiError.SessionExpired)
        // What the account may not see is not found, as everywhere else the profile's token is refused it.
        assertThat(refusals.refusal(response(403))).isEqualTo(ApiError.NotFound)
    }

    private fun response(code: Int) = Response.Builder()
        .request(Request.Builder().url("https://abs.example.com/api/items/li_8f2a/file").build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("")
        .body("".toResponseBody())
        .build()
}
