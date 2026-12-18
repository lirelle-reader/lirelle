package app.tfdn.lirelle.core.network

import com.google.common.truth.Truth.assertThat
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import org.junit.After
import org.junit.Before
import org.junit.Test

@Serializable
private data class SamplePayload(val name: String)

class KtorClientTest {

    private val server = MockWebServer()
    private val agent = formatUserAgent("0.7.0", "16", "Pixel 9")

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `a request sends Lirelle's User-Agent and deserializes JSON ignoring unknown keys`() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                headers = headersOf("Content-Type", "application/json"),
                body = """{"name":"Lirelle","extraField":42}""",
            ),
        )
        val client = newKtorClient(newPublicClient(agent))

        val response = client.get(server.url("/sample").toString())

        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        assertThat(response.body<SamplePayload>()).isEqualTo(SamplePayload("Lirelle"))
        assertThat(server.takeRequest().headers["User-Agent"]).isEqualTo("Lirelle/0.7.0 (Android 16; Pixel 9)")
    }

    @Test
    fun `a non-2xx response is returned without throwing`() = runTest {
        server.enqueue(MockResponse(code = 404, body = "missing"))
        val client = newKtorClient(newPublicClient(agent))

        val response = client.get(server.url("/missing").toString())

        assertThat(response.status).isEqualTo(HttpStatusCode.NotFound)
    }
}
