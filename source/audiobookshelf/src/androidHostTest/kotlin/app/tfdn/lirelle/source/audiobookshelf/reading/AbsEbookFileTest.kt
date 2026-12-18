package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.download
import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.di.AbsNetworkProfileModule
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.network.AbsFilePatience
import app.tfdn.lirelle.source.audiobookshelf.testing.FakeProfileSession
import app.tfdn.lirelle.source.audiobookshelf.testing.IndesNoiresId
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.MemoryEbookSights
import app.tfdn.lirelle.source.audiobookshelf.testing.ReadingRig
import app.tfdn.lirelle.source.audiobookshelf.testing.absSession
import app.tfdn.lirelle.source.audiobookshelf.testing.ebookFileId
import app.tfdn.lirelle.source.audiobookshelf.testing.libraryServer
import app.tfdn.lirelle.source.audiobookshelf.testing.profileClient
import app.tfdn.lirelle.source.audiobookshelf.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okio.IOException
import org.junit.After
import org.junit.Before
import org.junit.Test

/** What the server answers for Les Indes noires' ebook: made-up bytes, its type and its length. */
private const val Book = "PK the whole book, as the server keeps it"

/** An ordinary time-out, shorter than the server takes to start sending the ebook. */
private const val OrdinaryMillis = 200L
private const val PreparingMillis = 700L

/**
 * An item's primary ebook is read from its whole file (`GET api/items/:id/ebook`), on the session's server, the
 * profile's client adding the bearer; its address carries no token.
 */
class AbsEbookFileTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ReadingRig
    private val file = ebookFileId("item-indes-noires-expanded")
    private val ebookPath = "/api/items/$IndesNoiresId/ebook"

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

    private fun download(sink: OutputStream, progress: MutableList<DownloadProgress> = mutableListOf()) =
        runBlocking { rig.reader.download(file, audioless = false, sink) { progress += it } }

    @Test
    fun `the ebook is the item's ebook route, streamed into the sink with its progress and the bearer`() {
        routes.answer(ebookPath) {
            MockResponse(code = 200, headers = headersOf("Content-Type", "application/epub+zip"), body = Book)
        }
        val sink = ByteArrayOutputStream()
        val progress = mutableListOf<DownloadProgress>()

        val answer = download(sink, progress)

        assertThat(answer).isEqualTo(ApiResult.Success(Unit))
        assertThat(sink.toString(Charsets.UTF_8)).isEqualTo(Book)
        assertThat(progress.first()).isEqualTo(DownloadProgress(0, Book.length.toLong()))
        assertThat(progress.last()).isEqualTo(DownloadProgress(Book.length.toLong(), Book.length.toLong()))
        assertThat(routes.requests(ebookPath).single().headers["Authorization"]).startsWith("Bearer ")
    }

    @Test
    fun `the ebook is waited for on the profile's client, however long the server takes to send it`() {
        routes.answer(ebookPath) {
            MockResponse.Builder().body(Book).headersDelay(PreparingMillis, TimeUnit.MILLISECONDS).build()
        }
        val hurried = profileClient(FakeProfileSession(absSession(server.serverUrl))).newBuilder()
            .readTimeout(OrdinaryMillis, TimeUnit.MILLISECONDS)
            .build()
        val files = AbsNetworkProfileModule.ebookFileApi(hurried, AbsFilePatience(5.seconds))
        val reader = AbsReader(rig.browse.profileServer, rig.browse.progress, MemoryEbookSights(), files)
        val sink = ByteArrayOutputStream()

        val answer = runBlocking { reader.download(file, audioless = false, sink) {} }

        assertThat(answer).isEqualTo(ApiResult.Success(Unit))
        assertThat(sink.toString(Charsets.UTF_8)).isEqualTo(Book)
    }

    @Test
    fun `the long-transfer interceptor the source binds is Audiobookshelf's patience`() {
        assertThat(AbsNetworkProfileModule.longTransfer()).isInstanceOf(AbsFilePatience::class.java)
    }

    @Test
    fun `an item without an ebook, or one the account may not see, is not found`() {
        routes.fail(ebookPath, 404)
        assertThat((download(ByteArrayOutputStream()) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)

        routes.fail(ebookPath, 403)
        assertThat((download(ByteArrayOutputStream()) as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }

    @Test
    fun `a device that cannot take the bytes fails as the device's, not the server's`() {
        routes.answer(ebookPath) { MockResponse(code = 200, body = Book) }
        val full = object : OutputStream() {
            override fun write(b: Int) = throw IOException("No space left")
        }

        assertThat((download(full) as ApiResult.Failure).error).isEqualTo(ApiError.Unexpected)
    }

    @Test
    fun `a file of no item is not found, and nothing is asked`() {
        val answer = runBlocking { rig.reader.download(FileId("no-item"), false, ByteArrayOutputStream()) {} }

        assertThat((answer as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
        assertThat(routes.requests()).isEmpty()
    }

    @Test
    fun `the file's address is the item's ebook route on the profile's server, without a token`() {
        val url = rig.reader.fileUrl(file, audioless = false)

        assertThat(url).isEqualTo("${server.serverUrl}/api/items/$IndesNoiresId/ebook")
        assertThat(url).doesNotContain("token")
        assertThat(rig.reader.fileUrl(FileId("no-item"), audioless = false)).isNull()
    }

    @Test
    fun `a server kept under a path keeps it in the file's address`() {
        val session = FakeProfileSession(absSession("https://host.example/audiobookshelf"))
        val reader = AbsReader(
            libraryServer(server, session),
            AbsProgress({ emptyList() }, Clock.System::now),
            MemoryEbookSights(),
            rig.files,
        )

        assertThat(reader.fileUrl(file, audioless = false))
            .isEqualTo("https://host.example/audiobookshelf/api/items/$IndesNoiresId/ebook")
    }
}
