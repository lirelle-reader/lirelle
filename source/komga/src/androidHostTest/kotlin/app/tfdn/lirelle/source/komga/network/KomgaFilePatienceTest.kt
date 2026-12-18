package app.tfdn.lirelle.source.komga.network

import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

/** Whole book files get long-transfer read patience; ordinary Komga routes keep the client's own timeout. */
class KomgaFilePatienceTest {

    private var seenReadTimeoutMs = -1

    private val client = OkHttpClient.Builder()
        .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
        .addInterceptor(KomgaFilePatience(patience = 3.minutes))
        .addInterceptor { chain ->
            seenReadTimeoutMs = chain.readTimeoutMillis()
            Response.Builder()
                .request(chain.request())
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }
        .build()

    @Test
    fun `whole file routes extend read timeout, including under a base path`() {
        client.newCall(Request.Builder().url("https://komga.example/api/v1/books/0BK1A/file").build()).execute().close()
        assertThat(seenReadTimeoutMs).isEqualTo(3.minutes.inWholeMilliseconds.toInt())

        client.newCall(Request.Builder().url("https://komga.example/komga/api/v1/books/0BK1A/file").build())
            .execute().close()
        assertThat(seenReadTimeoutMs).isEqualTo(3.minutes.inWholeMilliseconds.toInt())
    }

    @Test
    fun `ordinary routes keep the client's read timeout`() {
        client.newCall(Request.Builder().url("https://komga.example/api/v1/books/0BK1A").build()).execute().close()
        assertThat(seenReadTimeoutMs).isEqualTo(10.seconds.inWholeMilliseconds.toInt())

        client.newCall(Request.Builder().url("https://komga.example/api/v1/books/0BK1A/pages/1").build())
            .execute().close()
        assertThat(seenReadTimeoutMs).isEqualTo(10.seconds.inWholeMilliseconds.toInt())
    }
}
