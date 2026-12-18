package app.tfdn.lirelle.source.audiobookshelf.downloads

import app.tfdn.lirelle.core.downloads.engine.Downloader
import app.tfdn.lirelle.core.downloads.engine.FetchResult
import app.tfdn.lirelle.core.downloads.model.DownloadFailure
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.network.ApiError
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val ItemId = "4c18e748-4cde-4876-8cac-4d20a40e0da7"
private const val Ino = "1032806435432659464"
private val Book = BookId(ItemId)
private val EbookFile = FileId("$ItemId:$Ino")

class AbsDownloadsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    @Test
    fun `an ebook and an audio track are downloaded from their file download route, keeping any base path`() {
        val root = AbsDownloadLocations { "https://abs.example.com" }
        val basePath = AbsDownloadLocations { "https://abs.example.com/audiobookshelf/" }

        assertThat(root.url(Book, FileSource.Whole(EbookFile)))
            .isEqualTo("https://abs.example.com/api/items/$ItemId/file/$Ino/download")
        assertThat(root.url(Book, FileSource.AudioAsset(Ino)))
            .isEqualTo("https://abs.example.com/api/items/$ItemId/file/$Ino/download")
        assertThat(basePath.url(Book, FileSource.Whole(EbookFile)))
            .isEqualTo("https://abs.example.com/audiobookshelf/api/items/$ItemId/file/$Ino/download")
        assertThat(basePath.url(Book, FileSource.AudioAsset(Ino)))
            .isEqualTo("https://abs.example.com/audiobookshelf/api/items/$ItemId/file/$Ino/download")
    }

    @Test
    fun `unsupported file sources, mismatched ids and missing server addresses give no URL`() {
        val locations = AbsDownloadLocations { "https://abs.example.com" }

        assertThat(locations.url(Book, FileSource.Page(EbookFile, PagedKind.Comic, 0))).isNull()
        assertThat(locations.url(Book, FileSource.Audioless(EbookFile))).isNull()
        assertThat(locations.url(Book, FileSource.ReadAlongTrack(EbookFile, "ch1.mp3"))).isNull()
        assertThat(locations.url(Book, FileSource.Whole(FileId("other-item:$Ino")))).isNull()
        assertThat(locations.url(Book, FileSource.Whole(FileId("not-an-abs-file")))).isNull()
        assertThat(locations.url(BookId("a/b"), FileSource.AudioAsset(Ino))).isNull()
        assertThat(locations.url(Book, FileSource.AudioAsset("bad/ino"))).isNull()
        assertThat(AbsDownloadLocations { null }.url(Book, FileSource.AudioAsset(Ino))).isNull()
        assertThat(AbsDownloadLocations { "" }.url(Book, FileSource.AudioAsset(Ino))).isNull()
    }

    @Test
    fun `a 403 refusal during a download fails as not allowed, while other statuses map as authenticated calls`() =
        runBlocking {
            val refusals = AbsDownloadRefusals()

            assertThat(refusals.failure(response(403))).isEqualTo(DownloadFailure.NotAllowed)
            assertThat(refusals.failure(response(401))).isEqualTo(DownloadFailure.Server(ApiError.SessionExpired))
            assertThat(refusals.failure(response(404))).isEqualTo(DownloadFailure.Server(ApiError.NotFound))
            assertThat(refusals.failure(response(429))).isEqualTo(DownloadFailure.Server(ApiError.TooManyAttempts))
            assertThat(refusals.failure(response(503))).isEqualTo(DownloadFailure.Server(ApiError.ServerFailed))

            server.enqueue(MockResponse(code = 403))
            val files = DownloadFiles(temp.newFolder("downloads").toOkioPath())
            val serverUrl = server.url("/").toString().trimEnd('/')
            val downloader = Downloader(
                client = OkHttpClient(),
                files = files,
                locations = AbsDownloadLocations { serverUrl },
                refusals = refusals,
                io = Dispatchers.IO,
            )
            val planned = PlannedFile("0001.mp3", FileSource.AudioAsset(Ino), "v1", 100L, true, FileKind.Audio)

            assertThat(downloader.fetch(Book, DownloadFormat.Audiobook, planned) {})
                .isEqualTo(FetchResult.Refused(DownloadFailure.NotAllowed))
        }

    private fun response(code: Int) = Response.Builder()
        .request(Request.Builder().url("https://abs.example.com/api/items/$ItemId/file/$Ino/download").build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("")
        .body("".toResponseBody())
        .build()
}
