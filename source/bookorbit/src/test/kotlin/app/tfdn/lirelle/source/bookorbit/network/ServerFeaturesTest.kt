package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.source.bookorbit.network.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.network.testing.pathText
import app.tfdn.lirelle.source.bookorbit.network.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class ServerFeaturesTest {

    private val server = MockWebServer()
    private var signedIn = true
    private lateinit var features: ServerFeatures

    @Before
    fun setUp() {
        server.start()
        features = ServerFeatures(
            api = ApiProvider(OkHttpClient(), ApiJson, AccountApi::class.java),
            errors = ErrorMapper(ApiJson),
            serverUrl = { if (signedIn) server.serverUrl else null },
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun appInfo(vararg names: String) =
        """{"version":"v3.10.0","features":[${names.joinToString(",") { "\"$it\"" }}]}"""

    @Test
    fun `a feature the server announces is there, another is not`() = runBlocking {
        server.enqueueJson(appInfo("book-links", "book-editions"))

        assertThat(features.has(ServerFeatures.BookEditions)).isTrue()
        assertThat(features.has("some-later-feature")).isFalse()
        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/app-info")
    }

    @Test
    fun `a server before 3_10 does not group editions`() = runBlocking {
        server.enqueueJson(appInfo("book-links", "reading-history"))

        assertThat(features.has(ServerFeatures.BookEditions)).isFalse()
    }

    @Test
    fun `a server that lists no features has none`() = runBlocking {
        server.enqueueJson("""{"version":"v3.4.0"}""")

        assertThat(features.has(ServerFeatures.BookEditions)).isFalse()
    }

    @Test
    fun `the server is asked once`() = runBlocking {
        server.enqueueJson(appInfo("book-editions"))

        features.has(ServerFeatures.BookEditions)
        features.has(ServerFeatures.BookEditions)
        features.has("book-links")

        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `two questions at once ask the server once`() = runBlocking {
        val slow = MockResponse.Builder()
            .addHeader("Content-Type", "application/json")
            .body(appInfo("book-editions"))
            .headersDelay(300, TimeUnit.MILLISECONDS)
            .build()
        // Two answers ready: a second request would be answered, and counted.
        server.enqueue(slow)
        server.enqueue(slow)

        val answers = List(2) { async(Dispatchers.IO) { features.has(ServerFeatures.BookEditions) } }.awaitAll()

        assertThat(answers).containsExactly(true, true)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `a failed read has no feature, and the server is asked again`() = runBlocking {
        server.enqueueJson("""{"statusCode":500,"message":"Internal server error"}""", code = 500)
        server.enqueueJson(appInfo("book-editions"))

        assertThat(features.has(ServerFeatures.BookEditions)).isFalse()
        assertThat(features.has(ServerFeatures.BookEditions)).isTrue()
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `without a session nothing is asked`() = runBlocking {
        signedIn = false

        assertThat(features.has(ServerFeatures.BookEditions)).isFalse()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `attested routes are supported when the neutral probe returns 200 and cached for the session`() = runBlocking {
        server.enqueueJson("""{"settings":{}}""")

        assertThat(features.supportsAttestedRoutes()).isTrue()
        assertThat(features.supportsAttestedRoutes()).isTrue()
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/user-preferences/annotation-colors")
    }

    @Test
    fun `two concurrent attested route probes ask the server once`() = runBlocking {
        val slow = MockResponse.Builder()
            .addHeader("Content-Type", "application/json")
            .body("""{"settings":{}}""")
            .headersDelay(300, TimeUnit.MILLISECONDS)
            .build()
        server.enqueue(slow)
        server.enqueue(slow)

        val answers = List(2) { async(Dispatchers.IO) { features.supportsAttestedRoutes() } }.awaitAll()

        assertThat(answers).containsExactly(true, true)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `attested routes are refused and cached on 403 APP_ATTEST_REQUIRED`() = runBlocking {
        server.enqueueJson(
            """{"statusCode":403,"message":"App attestation required","errorCode":"APP_ATTEST_REQUIRED"}""",
            code = 403,
        )

        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `attested routes are refused and cached on 403 API_KEY_ROUTE_FORBIDDEN`() = runBlocking {
        server.enqueueJson(
            """{"statusCode":403,"message":"API keys cannot use this route","errorCode":"API_KEY_ROUTE_FORBIDDEN"}""",
            code = 403,
        )

        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `attested routes are unsupported and cached on 404`() = runBlocking {
        server.enqueueJson("""{"statusCode":404,"message":"Not found"}""", code = 404)

        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `transient probe failures are not cached and retry on the next check`() = runBlocking {
        server.enqueueJson("""{"statusCode":500,"message":"Internal server error"}""", code = 500)
        server.enqueueJson("""{"statusCode":401,"message":"Unauthorized"}""", code = 401)
        server.enqueueJson("""{"statusCode":403,"message":"Forbidden resource"}""", code = 403)
        server.enqueueJson("""{"settings":{}}""")

        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(features.supportsAttestedRoutes()).isTrue()
        assertThat(server.requestCount).isEqualTo(4)
    }

    @Test
    fun `markAttestedRoutesLocked flips a cached unlocked state without another request`() = runBlocking {
        server.enqueueJson("""{"settings":{}}""")

        assertThat(features.supportsAttestedRoutes()).isTrue()
        features.markAttestedRoutesLocked()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `markAttestedRoutesLocked during an in-flight probe is not overwritten by a 200 response`() = runBlocking {
        val slow = MockResponse.Builder()
            .addHeader("Content-Type", "application/json")
            .body("""{"settings":{}}""")
            .headersDelay(300, TimeUnit.MILLISECONDS)
            .build()
        server.enqueue(slow)

        val probe = async(Dispatchers.IO) { features.supportsAttestedRoutes() }
        delay(50)
        features.markAttestedRoutesLocked()

        assertThat(probe.await()).isFalse()
        assertThat(features.supportsAttestedRoutes()).isFalse()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `app-info and attested route probes are independent`() = runBlocking {
        server.enqueueJson(appInfo("book-editions"))

        assertThat(features.has(ServerFeatures.BookEditions)).isTrue()
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(server.takeRequest().pathText()).isEqualTo("/api/v1/app-info")
    }
}
