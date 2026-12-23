package app.tfdn.lirelle.wear.download

import app.tfdn.lirelle.core.watch.WatchAudioKind
import app.tfdn.lirelle.core.watch.WatchBookManifest
import app.tfdn.lirelle.core.watch.WatchDownloadSourceSpec
import app.tfdn.lirelle.core.watch.WatchTrack
import app.tfdn.lirelle.core.watch.WatchWireMessage
import app.tfdn.lirelle.wear.storage.WatchLibraryStore
import com.google.common.truth.Truth.assertThat
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalEncodingApi::class)
class WatchDownloadEngineTest {

    private val server = MockWebServer()
    private val fs = FakeFileSystem()
    private val root = "/watch".toPath()
    private lateinit var store: WatchLibraryStore
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server.start()
        store = WatchLibraryStore(root, fs)
        client = OkHttpClient()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `downloads direct ticket with Bearer header and resumes partial file with Range and If-Range`() = runBlocking {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val manifest = WatchBookManifest(
            profileId = "p1",
            bookId = "b42",
            title = "Dune",
            authors = listOf("Frank Herbert"),
            coverFilename = "cover.jpg",
            kind = WatchAudioKind.Audiobook,
            tracks = listOf(WatchTrack(0, "track-0.m4b", "audio/mp4", 10L, 60_000L)),
            source = WatchDownloadSourceSpec.DirectTicket(
                baseUrl = baseUrl,
                bearerToken = "watch-ticket-placeholder",
                expiresAtEpochMs = 1_900_000_000_000L,
                trackPaths = listOf("/api/v1/watch-downloads/files/10"),
                coverPath = "/api/v1/watch-downloads/books/42/cover",
            ),
        )
        // Pre-populate a 4-byte .part file and ETag to exercise Range + If-Range resume.
        val staging = store.stagingDirectory("tx-resume")
        fs.createDirectories(staging)
        fs.write(staging / "track-0.m4b.part") { writeUtf8("0123") }
        fs.write(staging / "track-0.m4b.etag") { writeUtf8("\"etag-v1\"") }

        server.enqueue(MockResponse(code = 200, body = "COVER"))
        server.enqueue(
            MockResponse(
                code = 206,
                headers = headersOf("ETag", "\"etag-v1\"", "Content-Range", "bytes 4-9/10"),
                body = "456789",
            ),
        )

        val engine = WatchDownloadEngine(client, store, fs, nowEpochMs = { 5_000L })
        val outcome = engine.download("tx-resume", manifest) { _, _ -> }
        val completed = outcome as WatchDownloadOutcome.Completed
        assertThat(completed.book.totalBytes).isEqualTo(10L)

        val bookDir = store.bookDirectory("p1", "b42")
        assertThat(fs.read(bookDir / "track-0.m4b") { readUtf8() }).isEqualTo("0123456789")
        assertThat(fs.read(bookDir / "cover.jpg") { readUtf8() }).isEqualTo("COVER")

        val coverReq = server.takeRequest()
        assertThat(coverReq.headers["Authorization"]).isEqualTo("Bearer watch-ticket-placeholder")
        val trackReq = server.takeRequest()
        assertThat(trackReq.headers["Authorization"]).isEqualTo("Bearer watch-ticket-placeholder")
        assertThat(trackReq.headers["Range"]).isEqualTo("bytes=4-")
        assertThat(trackReq.headers["If-Range"]).isEqualTo("\"etag-v1\"")
    }

    @Test
    fun `401 reports ticketExpired failure`() = runBlocking {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val manifest = WatchBookManifest(
            profileId = "p1",
            bookId = "b42",
            title = "Dune",
            authors = listOf("Frank Herbert"),
            kind = WatchAudioKind.Audiobook,
            tracks = listOf(WatchTrack(0, "track-0.m4b", "audio/mp4", 10L, 60_000L)),
            source = WatchDownloadSourceSpec.DirectTicket(
                baseUrl = baseUrl,
                bearerToken = "expired-ticket-placeholder",
                expiresAtEpochMs = 1_000L,
                trackPaths = listOf("/api/v1/watch-downloads/files/10"),
            ),
        )
        server.enqueue(MockResponse(code = 401))

        val engine = WatchDownloadEngine(client, store, fs)
        val outcome = engine.download("tx-expired", manifest) { _, _ -> } as WatchDownloadOutcome.Failed
        assertThat(outcome.ticketExpired).isTrue()
    }

    @Test
    fun `phone relay falls back to RFCOMM chunks when Wi-Fi host is absent`() = runBlocking {
        val manifest = WatchBookManifest(
            profileId = "p1",
            bookId = "b99",
            title = "Offline Book",
            authors = listOf("Author"),
            kind = WatchAudioKind.Audiobook,
            tracks = listOf(WatchTrack(0, "track-0.mp3", "audio/mpeg", 10L, 60_000L)),
            source = WatchDownloadSourceSpec.PhoneRelay(
                host = null,
                port = null,
                sessionToken = "relay-placeholder",
                fallbackRfcomm = true,
            ),
        )
        val chunks = listOf("hello", "world")
        val engine = WatchDownloadEngine(
            httpClient = client,
            store = store,
            fileSystem = fs,
            rfcommFetcher = { transferId, fileIndex, isCover, offset ->
                val idx = if (offset == 0L) 0 else 1
                WatchWireMessage.RelayFileChunk(
                    transferId = transferId,
                    fileIndex = fileIndex,
                    isCover = isCover,
                    offsetBytes = offset,
                    dataBase64 = Base64.encode(chunks[idx].encodeToByteArray()),
                    eof = idx == 1,
                )
            },
        )

        val outcome = engine.download("tx-rfcomm", manifest) { _, _ -> } as WatchDownloadOutcome.Completed
        assertThat(outcome.book.totalBytes).isEqualTo(10L)
        val bookDir = store.bookDirectory("p1", "b99")
        assertThat(fs.read(bookDir / "track-0.mp3") { readUtf8() }).isEqualTo("helloworld")
    }
}
