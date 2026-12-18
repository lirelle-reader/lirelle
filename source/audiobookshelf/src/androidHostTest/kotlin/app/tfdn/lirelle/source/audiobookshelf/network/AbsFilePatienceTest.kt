package app.tfdn.lirelle.source.audiobookshelf.network

import com.google.common.truth.Truth.assertThat
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

private const val Item = "4c18e748-4cde-4876-8cac-4d20a40e0da7"

/** Audiobookshelf's audio files and ebooks are waited for longer than an ordinary answer; its other answers are not. */
class AbsFilePatienceTest {

    private val server = MockWebServer()
    private val client = OkHttpClient.Builder()
        .readTimeout(200, TimeUnit.MILLISECONDS)
        .addInterceptor(AbsFilePatience(5.seconds))
        .build()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun slow() = MockResponse.Builder().body("sound").headersDelay(700, TimeUnit.MILLISECONDS).build()

    private fun get(path: String) = client.newCall(Request.Builder().url(server.url(path)).build()).execute()

    @Test
    fun `an audio file and a kept file download are waited for, however long the server takes to send them`() {
        server.enqueue(slow())
        server.enqueue(slow())
        server.enqueue(slow())

        get("/api/items/$Item/file/1360199817263853990").use { assertThat(it.body.string()).isEqualTo("sound") }
        get("/api/items/$Item/file/1360199817263853990/download").use {
            assertThat(it.body.string()).isEqualTo("sound")
        }
        get("/audiobookshelf/api/items/$Item/file/1360199817263853990/download").use {
            assertThat(it.body.string()).isEqualTo("sound")
        }
    }

    @Test
    fun `an ebook is waited for, under a path of its own too`() {
        server.enqueue(slow())
        server.enqueue(slow())

        get("/api/items/$Item/ebook").use { assertThat(it.body.string()).isEqualTo("sound") }
        get("/audiobookshelf/api/items/$Item/ebook").use { assertThat(it.body.string()).isEqualTo("sound") }
    }

    @Test
    fun `the item and the progress keep the ordinary time-out`() {
        server.enqueue(slow())
        server.enqueue(slow())

        assertThrows(SocketTimeoutException::class.java) { get("/api/items/$Item?expanded=1").close() }
        assertThrows(SocketTimeoutException::class.java) { get("/api/me/progress/$Item").close() }
    }

    @Test
    fun `a server under a path of its own is waited for too`() {
        server.enqueue(slow())

        get("/audiobookshelf/api/items/$Item/file/-1363799152246921558").use {
            assertThat(it.body.string()).isEqualTo("sound")
        }
    }
}
