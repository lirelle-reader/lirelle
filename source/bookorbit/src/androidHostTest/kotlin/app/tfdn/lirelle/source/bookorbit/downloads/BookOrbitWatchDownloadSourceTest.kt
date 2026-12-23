package app.tfdn.lirelle.source.bookorbit.downloads

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.watch.WatchTicketResult
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.fileIdOf
import app.tfdn.lirelle.source.bookorbit.network.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.network.testing.pathText
import app.tfdn.lirelle.source.bookorbit.network.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class BookOrbitWatchDownloadSourceTest {

    private val server = MockWebServer()
    private lateinit var features: ServerFeatures
    private lateinit var source: BookOrbitWatchDownloadSource

    private val bookId = bookIdOf(42)
    private val fileId1 = fileIdOf(101)
    private val fileId2 = fileIdOf(102)

    @Before
    fun setUp() {
        server.start()
        val client = OkHttpClient()
        val errors = ErrorMapper(ApiJson)
        features = ServerFeatures(
            api = ApiProvider(client, ApiJson, create = ::AccountApi),
            errors = errors,
            serverUrl = { server.serverUrl },
        )
        source = BookOrbitWatchDownloadSource(
            api = ApiProvider(client, ApiJson, create = ::WatchDownloadApi),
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
        assertThat(source.supportsWatchDownloads()).isTrue()
        server.takeRequest()
    }

    @Test
    fun `issueAudiobookTicket posts deduplicated fileIds and parses ticket`() = runBlocking {
        unlockServer()
        server.enqueueJson(
            """
            {
              "token": "watch-ticket-placeholder",
              "expiresAt": "2026-12-24T04:00:00.000Z",
              "files": [
                {
                  "fileId": 101,
                  "format": "m4b",
                  "sizeBytes": 12345678,
                  "downloadPath": "/api/v1/watch-downloads/files/101"
                }
              ],
              "coverPath": "/api/v1/watch-downloads/books/42/cover"
            }
            """.trimIndent(),
            code = 201,
        )

        val result = source.issueAudiobookTicket(bookId, listOf(fileId1, fileId1))
        val issued = result as WatchTicketResult.Issued
        assertThat(issued.ticket.token).isEqualTo("watch-ticket-placeholder")
        assertThat(issued.ticket.expiresAt).isEqualTo(Instant.parse("2026-12-24T04:00:00.000Z"))
        assertThat(issued.ticket.coverPath).isEqualTo("/api/v1/watch-downloads/books/42/cover")
        assertThat(issued.ticket.files).hasSize(1)
        assertThat(issued.ticket.files.first().fileId).isEqualTo(fileId1)
        assertThat(issued.ticket.files.first().format).isEqualTo("m4b")
        assertThat(issued.ticket.files.first().sizeBytes).isEqualTo(12345678L)

        val req = server.takeRequest()
        assertThat(req.method).isEqualTo("POST")
        assertThat(req.pathText()).isEqualTo("/api/v1/watch-downloads")
        assertThat(req.body!!.utf8()).isEqualTo("""{"bookId":42,"fileIds":[101]}""")
    }

    @Test
    fun `issueMediaOverlayTicket posts hrefs and parses resources`() = runBlocking {
        unlockServer()
        server.enqueueJson(
            """
            {
              "token": "overlay-ticket-placeholder",
              "expiresAt": "2026-12-24T05:00:00.000Z",
              "files": [
                {
                  "href": "OEBPS/audio/ch01.mp3",
                  "mediaType": "audio/mpeg",
                  "sizeBytes": 4096000,
                  "downloadPath": "/api/v1/watch-downloads/media-overlay/files/0"
                }
              ],
              "coverPath": null
            }
            """.trimIndent(),
            code = 201,
        )

        val result = source.issueMediaOverlayTicket(
            bookId = bookId,
            fileId = fileId2,
            hrefs = listOf(" OEBPS/audio/ch01.mp3 ", "", "OEBPS/audio/ch01.mp3"),
        )
        val issued = result as WatchTicketResult.Issued
        assertThat(issued.ticket.token).isEqualTo("overlay-ticket-placeholder")
        assertThat(issued.ticket.coverPath).isNull()
        assertThat(issued.ticket.files).hasSize(1)
        assertThat(issued.ticket.files.first().href).isEqualTo("OEBPS/audio/ch01.mp3")
        assertThat(issued.ticket.files.first().downloadPath)
            .isEqualTo("/api/v1/watch-downloads/media-overlay/files/0")

        val req = server.takeRequest()
        assertThat(req.method).isEqualTo("POST")
        assertThat(req.pathText()).isEqualTo("/api/v1/watch-downloads/media-overlay")
        assertThat(req.body!!.utf8())
            .isEqualTo("""{"bookId":42,"fileId":102,"hrefs":["OEBPS/audio/ch01.mp3"]}""")
    }

    @Test
    fun `attestation 403 locks server features and returns Unavailable`() = runBlocking {
        unlockServer()
        server.enqueueJson("""{"errorCode":"APP_ATTEST_REQUIRED","message":"Attestation required"}""", code = 403)

        val result = source.issueAudiobookTicket(bookId, listOf(fileId1))
        assertThat(result).isEqualTo(WatchTicketResult.Unavailable)
        assertThat(source.supportsWatchDownloads()).isFalse()

        // Subsequent call short-circuits without hitting the server again.
        val countBefore = server.requestCount
        assertThat(source.issueAudiobookTicket(bookId, listOf(fileId1))).isEqualTo(WatchTicketResult.Unavailable)
        assertThat(server.requestCount).isEqualTo(countBefore)
    }

    @Test
    fun `404 returns Unavailable for older servers without watch-downloads`() = runBlocking {
        unlockServer()
        server.enqueue(MockResponse(code = 404))

        val result = source.issueAudiobookTicket(bookId, listOf(fileId1))
        assertThat(result).isEqualTo(WatchTicketResult.Unavailable)
    }

    @Test
    fun `non-attestation 403 returns Forbidden`() = runBlocking {
        unlockServer()
        server.enqueueJson("""{"message":"Missing permission: library_download"}""", code = 403)

        val result = source.issueAudiobookTicket(bookId, listOf(fileId1))
        assertThat(result).isEqualTo(WatchTicketResult.Forbidden)
    }

    @Test
    fun `500 maps to Error`() = runBlocking {
        unlockServer()
        server.enqueue(MockResponse(code = 500))

        val result = source.issueAudiobookTicket(bookId, listOf(fileId1))
        assertThat(result).isEqualTo(WatchTicketResult.Error(ApiError.ServerFailed))
    }

    @Test
    fun `empty inputs short-circuit as Unavailable without network calls`() = runBlocking {
        assertThat(source.issueAudiobookTicket(bookId, emptyList())).isEqualTo(WatchTicketResult.Unavailable)
        assertThat(source.issueMediaOverlayTicket(bookId, fileId1, listOf("  ")))
            .isEqualTo(WatchTicketResult.Unavailable)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `transient probe failure returns Error and remains recoverable`() = runBlocking {
        server.enqueue(MockResponse(code = 500))
        assertThat(source.issueAudiobookTicket(bookId, listOf(fileId1)))
            .isEqualTo(WatchTicketResult.Error(ApiError.ServerFailed))

        // Next call probes again and succeeds when server recovers.
        server.enqueueJson("""{"settings":{}}""")
        server.enqueueJson(
            """{"token":"watch-ticket-placeholder","expiresAt":"2026-12-24T04:00:00.000Z","files":[]}""",
            code = 201,
        )
        val recovered = source.issueAudiobookTicket(bookId, listOf(fileId1))
        assertThat(recovered).isInstanceOf(WatchTicketResult.Issued::class.java)
    }

    @Test
    fun `probe 401 returns SessionExpired error`() = runBlocking {
        server.enqueue(MockResponse(code = 401))
        assertThat(source.issueAudiobookTicket(bookId, listOf(fileId1)))
            .isEqualTo(WatchTicketResult.Error(ApiError.SessionExpired))
    }

    @Test
    fun `invalid expiresAt returns Unexpected error instead of epoch`() = runBlocking {
        unlockServer()
        server.enqueueJson(
            """{"token":"watch-ticket-placeholder","expiresAt":"not-a-timestamp","files":[]}""",
            code = 201,
        )
        assertThat(source.issueAudiobookTicket(bookId, listOf(fileId1)))
            .isEqualTo(WatchTicketResult.Error(ApiError.Unexpected))
    }

    @Test
    fun `password-change 403 preserves DefaultPasswordMustChange error`() = runBlocking {
        unlockServer()
        server.enqueueJson("""{"message":"Password change required"}""", code = 403)
        assertThat(source.issueAudiobookTicket(bookId, listOf(fileId1)))
            .isEqualTo(WatchTicketResult.Error(ApiError.DefaultPasswordMustChange))
    }
}
