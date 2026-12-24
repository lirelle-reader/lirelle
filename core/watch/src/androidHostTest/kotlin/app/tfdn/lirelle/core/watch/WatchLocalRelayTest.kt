package app.tfdn.lirelle.core.watch

import com.google.common.truth.Truth.assertThat
import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WatchLocalRelayTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val client = OkHttpClient()
    private val relay = WatchLocalRelay(
        hostProvider = { "127.0.0.1" },
        fileSystem = FileSystem.SYSTEM,
        bindAddress = InetAddress.getLoopbackAddress(),
    )

    @After
    fun tearDown() {
        relay.shutdown()
    }

    private fun registerSampleFiles(): String {
        val audioFile = tempFolder.newFile("chapter1.m4b").apply {
            writeBytes("0123456789abcdefghij".encodeToByteArray())
        }
        val coverFile = tempFolder.newFile("cover.jpg").apply {
            writeBytes("JPEGDATA".encodeToByteArray())
        }
        val endpoint = relay.register(
            transferId = "tx-1",
            bundle = WatchRelayBundle(
                tracks = listOf(
                    WatchRelayAsset.LocalFile(
                        path = audioFile.toOkioPath(),
                        mimeType = "audio/mp4",
                        sizeBytes = audioFile.length(),
                    ),
                ),
                cover = WatchRelayAsset.LocalFile(
                    path = coverFile.toOkioPath(),
                    mimeType = "image/jpeg",
                    sizeBytes = coverFile.length(),
                ),
            ),
        )
        assertThat(endpoint.host).isEqualTo("127.0.0.1")
        assertThat(endpoint.port).isNotNull()
        return "http://${endpoint.host}:${endpoint.port}/watch/${endpoint.sessionToken}"
    }

    @Test
    fun `serves local file with GET, HEAD, cover, and rejects wrong token`() {
        val base = registerSampleFiles()
        client.newCall(Request.Builder().url("$base/track/0").build()).execute().use { res ->
            assertThat(res.code).isEqualTo(200)
            assertThat(res.header("Content-Type")).isEqualTo("audio/mp4")
            assertThat(res.header("Accept-Ranges")).isEqualTo("bytes")
            assertThat(res.body.string()).isEqualTo("0123456789abcdefghij")
        }
        client.newCall(Request.Builder().url("$base/track/0").head().build()).execute().use { res ->
            assertThat(res.code).isEqualTo(200)
            assertThat(res.header("Content-Length")).isEqualTo("20")
        }
        client.newCall(Request.Builder().url("$base/cover").build()).execute().use { res ->
            assertThat(res.code).isEqualTo(200)
            assertThat(res.header("Content-Type")).isEqualTo("image/jpeg")
            assertThat(res.body.string()).isEqualTo("JPEGDATA")
        }
        val badUrl = base.substringBefore("/watch/") + "/watch/wrong-token/track/0"
        client.newCall(Request.Builder().url(badUrl).build()).execute().use { res ->
            assertThat(res.code).isEqualTo(403)
        }
    }

    @Test
    fun `serves byte ranges with 206 and rejects unsatisfiable range with 416`() {
        val base = registerSampleFiles()
        client.newCall(
            Request.Builder().url("$base/track/0").header("Range", "bytes=4-9").build(),
        ).execute().use { res ->
            assertThat(res.code).isEqualTo(206)
            assertThat(res.header("Content-Range")).isEqualTo("bytes 4-9/20")
            assertThat(res.body.string()).isEqualTo("456789")
        }
        client.newCall(
            Request.Builder().url("$base/track/0").header("Range", "bytes=15-").build(),
        ).execute().use { res ->
            assertThat(res.code).isEqualTo(206)
            assertThat(res.header("Content-Range")).isEqualTo("bytes 15-19/20")
            assertThat(res.body.string()).isEqualTo("fghij")
        }
        client.newCall(
            Request.Builder().url("$base/track/0").header("Range", "bytes=50-60").build(),
        ).execute().use { res ->
            assertThat(res.code).isEqualTo(416)
            assertThat(res.header("Content-Range")).isEqualTo("bytes */20")
        }
    }

    @Test
    fun `serves remote stream and RFCOMM fallback chunks`() = runBlocking {
        val payload = "remote-audiobook-bytes-1234567890".encodeToByteArray()
        val endpoint = relay.register(
            transferId = "tx-remote",
            bundle = WatchRelayBundle(
                tracks = listOf(
                    WatchRelayAsset.RemoteStream(
                        mimeType = "audio/mpeg",
                        sizeBytes = payload.size.toLong(),
                        openRange = { start, end ->
                            Buffer().write(payload, start.toInt(), (end - start + 1).toInt())
                        },
                    ),
                ),
            ),
        )
        val url = "http://${endpoint.host}:${endpoint.port}/watch/${endpoint.sessionToken}/track/0"

        client.newCall(
            Request.Builder().url(url).header("Range", "bytes=7-15").build(),
        ).execute().use { res ->
            assertThat(res.code).isEqualTo(206)
            assertThat(res.body.string()).isEqualTo("audiobook")
        }

        val chunk1 = relay.readChunk("tx-remote", fileIndex = 0, isCover = false, offsetBytes = 0L, maxBytes = 10)
        assertThat(chunk1!!.bytes.decodeToString()).isEqualTo("remote-aud")
        assertThat(chunk1.eof).isFalse()

        val chunk2 = relay.readChunk("tx-remote", fileIndex = 0, isCover = false, offsetBytes = 10L, maxBytes = 100)
        assertThat(chunk2!!.bytes.decodeToString()).isEqualTo("iobook-bytes-1234567890")
        assertThat(chunk2.eof).isTrue()

        relay.unregister("tx-remote")
        assertThat(relay.readChunk("tx-remote", fileIndex = 0, isCover = false, offsetBytes = 0L)).isNull()
    }
}
