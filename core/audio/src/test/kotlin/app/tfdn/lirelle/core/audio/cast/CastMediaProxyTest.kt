package app.tfdn.lirelle.core.audio.cast

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Path
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.net.Socket

class CastMediaProxyTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun servesLocalOfflineFileWithRangeSupportAndRejectsWrongToken() {
        val offlineFile = tempFolder.newFile("book.m4b").apply {
            writeBytes("0123456789abcdefghij".encodeToByteArray())
        }.toOkioPath()
        val downloaded = object : DownloadedFiles {
            override suspend fun text(bookId: BookId, fileId: FileId): Path? = null
            override fun audio(url: String): Path? = if (url == "https://example.test/audio/1") offlineFile else null
        }

        val proxy = CastMediaProxy(
            bindAddress = InetAddress.getLoopbackAddress(),
            audioClient = client,
            coverClient = client,
            downloaded = downloaded,
            scope = scope,
        )
        proxy.setCatalog(listOf(ProxyAsset("https://example.test/audio/1", "audio/mp4")), coverUrl = null)
        proxy.start()

        proxy.use {
            // Full GET -> 200 OK
            client.newCall(Request.Builder().url(proxy.assetUrl(0)).build()).execute().use { res ->
                assertThat(res.code).isEqualTo(200)
                assertThat(res.header("Content-Type")).isEqualTo("audio/mp4")
                assertThat(res.header("Accept-Ranges")).isEqualTo("bytes")
                assertThat(res.body.string()).isEqualTo("0123456789abcdefghij")
            }

            // Range GET -> 206 Partial Content
            client.newCall(
                Request.Builder().url(proxy.assetUrl(0)).header("Range", "bytes=10-14").build(),
            ).execute().use { res ->
                assertThat(res.code).isEqualTo(206)
                assertThat(res.header("Content-Range")).isEqualTo("bytes 10-14/20")
                assertThat(res.body.string()).isEqualTo("abcde")
            }

            // HEAD -> 200 OK with Content-Length and empty body
            client.newCall(Request.Builder().url(proxy.assetUrl(0)).head().build()).execute().use { res ->
                assertThat(res.code).isEqualTo(200)
                assertThat(res.header("Content-Length")).isEqualTo("20")
                assertThat(res.body.string()).isEmpty()
            }

            // Wrong token -> 403 Forbidden
            val badUrl = "http://127.0.0.1:${proxy.port}/cast/wrong-token/asset/0"
            client.newCall(Request.Builder().url(badUrl).build()).execute().use { res ->
                assertThat(res.code).isEqualTo(403)
            }
        }
    }

    @Test
    fun relaysAuthenticatedRemoteStreamAndCover() {
        val upstream = MockWebServer()
        upstream.start()
        try {
            upstream.enqueue(
                MockResponse.Builder()
                    .code(206)
                    .addHeader("Content-Type", "audio/mpeg")
                    .addHeader("Content-Range", "bytes 0-4/10")
                    .addHeader("Content-Length", "5")
                    .body("hello")
                    .build(),
            )
            upstream.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "image/jpeg")
                    .body("jpeg-bytes")
                    .build(),
            )

            val authedClient = client.newBuilder()
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("X-Test-Session", "demo").build())
                }
                .build()

            val proxy = CastMediaProxy(
                bindAddress = InetAddress.getLoopbackAddress(),
                audioClient = authedClient,
                coverClient = authedClient,
                downloaded = DownloadedFiles.None,
                scope = scope,
            )
            proxy.setCatalog(
                assets = listOf(ProxyAsset(upstream.url("/stream.mp3").toString(), "audio/mpeg")),
                coverUrl = upstream.url("/cover.jpg").toString(),
            )
            proxy.start()

            proxy.use {
                client.newCall(
                    Request.Builder().url(proxy.assetUrl(0)).header("Range", "bytes=0-4").build(),
                ).execute().use { res ->
                    assertThat(res.code).isEqualTo(206)
                    assertThat(res.body.string()).isEqualTo("hello")
                }
                val audioReq = upstream.takeRequest()
                assertThat(audioReq.headers["X-Test-Session"]).isEqualTo("demo")
                assertThat(audioReq.headers["Range"]).isEqualTo("bytes=0-4")

                client.newCall(Request.Builder().url(proxy.coverProxyUrl()!!).build()).execute().use { res ->
                    assertThat(res.code).isEqualTo(200)
                    assertThat(res.header("Cache-Control")).isEqualTo("no-store")
                    assertThat(res.body.string()).isEqualTo("jpeg-bytes")
                }
                val coverReq = upstream.takeRequest()
                assertThat(coverReq.headers["X-Test-Session"]).isEqualTo("demo")
            }
        } finally {
            upstream.close()
        }
    }

    @Test
    fun setCatalogBumpsUrlVersionAndRejectsStaleUrls() {
        val offlineFile = tempFolder.newFile("part.mp3").apply { writeBytes("abc".encodeToByteArray()) }.toOkioPath()
        val downloaded = object : DownloadedFiles {
            override suspend fun text(bookId: BookId, fileId: FileId): Path? = null
            override fun audio(url: String): Path? = offlineFile
        }
        val proxy = CastMediaProxy(
            bindAddress = InetAddress.getLoopbackAddress(),
            audioClient = client,
            coverClient = client,
            downloaded = downloaded,
            scope = scope,
        )
        proxy.start()
        proxy.use {
            proxy.setCatalog(
                assets = listOf(ProxyAsset("https://example.test/1.mp3", "audio/mpeg")),
                coverUrl = "https://example.test/cover1.jpg",
            )
            val firstAssetUrl = proxy.assetUrl(0)
            val firstCoverUrl = proxy.coverProxyUrl()
            proxy.setCatalog(
                assets = listOf(ProxyAsset("https://example.test/2.mp3", "audio/mpeg")),
                coverUrl = "https://example.test/cover2.jpg",
            )
            assertThat(proxy.assetUrl(0)).isNotEqualTo(firstAssetUrl)
            assertThat(proxy.coverProxyUrl()).isNotEqualTo(firstCoverUrl)

            client.newCall(Request.Builder().url(firstAssetUrl).build()).execute().use { res ->
                assertThat(res.code).isEqualTo(404)
            }
            client.newCall(Request.Builder().url(proxy.assetUrl(0)).build()).execute().use { res ->
                assertThat(res.code).isEqualTo(200)
            }
        }
    }

    @Test
    fun oversizedRequestLineIsRejectedWithoutReadingItAll() {
        val proxy = CastMediaProxy(
            bindAddress = InetAddress.getLoopbackAddress(),
            audioClient = client,
            coverClient = client,
            downloaded = DownloadedFiles.None,
            scope = scope,
        )
        proxy.start()
        proxy.use {
            Socket(InetAddress.getLoopbackAddress(), proxy.port).use { socket ->
                socket.soTimeout = 5_000
                val out = socket.getOutputStream()
                // No newline: the proxy must give up after its line limit and close the connection.
                runCatching {
                    out.write(ByteArray(64 * 1024) { 'a'.code.toByte() })
                    out.flush()
                }
                assertThat(socket.getInputStream().read()).isEqualTo(-1)
            }
        }
    }
}
