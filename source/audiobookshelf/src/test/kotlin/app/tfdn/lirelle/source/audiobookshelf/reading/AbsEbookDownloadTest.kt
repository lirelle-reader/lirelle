package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.ForwardingSource
import okio.buffer
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The ebook's answer is always closed, whatever stops its fetch. */
class AbsEbookDownloadTest {

    private val server = MockWebServer()
    private val closed = AtomicBoolean(false)
    private lateinit var api: AbsEbookFileApi

    @Before
    fun setUp() {
        server.start()
        val tracking = Interceptor { chain ->
            val response = chain.proceed(chain.request())
            val body = response.body
            val tracked = object : ForwardingSource(body.source()) {
                override fun close() {
                    closed.set(true)
                    super.close()
                }
            }
            response.newBuilder()
                .body(tracked.buffer().asResponseBody(body.contentType(), body.contentLength()))
                .build()
        }
        val client = OkHttpClient.Builder().addInterceptor(tracking).build()
        api = AbsEbookFileApi(newKtorClient(client, AbsJson, delegateRedirectsToOkHttp = true))
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `a fetch cancelled as its answer comes still closes the answer`() = runBlocking<Unit> {
        server.enqueue(MockResponse(code = 200, body = "PK the book"))

        launch {
            AbsEbookDownload.fetch(api, server.serverUrl, "item", ByteArrayOutputStream()) {
                cancel("cancelled as the answer arrives")
            }
        }.join()

        assertThat(closed.get()).isTrue()
    }
}
