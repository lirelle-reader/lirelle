package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.formatDeviceLabel
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.ReplacedSession
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.UserProfile
import app.tfdn.lirelle.source.komga.testing.AnnJson
import app.tfdn.lirelle.source.komga.testing.MemoryStore
import app.tfdn.lirelle.source.komga.testing.TheKey
import app.tfdn.lirelle.source.komga.testing.TheKeyId
import app.tfdn.lirelle.source.komga.testing.enqueueChallenge
import app.tfdn.lirelle.source.komga.testing.enqueueJson
import app.tfdn.lirelle.source.komga.testing.enqueueNoContent
import app.tfdn.lirelle.source.komga.testing.pathText
import app.tfdn.lirelle.source.komga.testing.serverUrl
import com.google.common.truth.Truth.assertThat
import java.security.MessageDigest
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

private const val Email = "ann@example.com"

/** A key the user created in Komga's web interface. */
private const val Pasted = "p45t3d-k3y-0f-th3-us3r"

/** Deterministic id for [Pasted]: "pasted-" and the beginning of its SHA-256, never the key itself. */
private val PastedId = "pasted-" + MessageDigest.getInstance("SHA-256").digest(Pasted.toByteArray())
    .joinToString("") { "%02x".format(it) }.take(12)

/**
 * Signing in to Komga with a key the user pasted: the account is read with it, nothing is minted on the server, and
 * a Komga profile is saved with the key marked as the user's own (`ownedByApp = false`).
 */
class KomgaKeySignInTest {

    private val server = MockWebServer()
    private val elsewhere = MockWebServer()
    private val store = MemoryStore()
    private lateinit var url: String
    private lateinit var signIn: KomgaSignIn

    private val ann = UserProfile("0B5Y2S1ZK4N7Q", Email, Email, Email, canDownload = true, avatarUrl = null)

    @Before
    fun setUp() {
        server.start()
        url = server.serverUrl
        signIn = KomgaSignIn(
            store = store,
            api = KomgaPublicApi(
                newKtorClient(komgaSignInClient(OkHttpClient()), KomgaJson, delegateRedirectsToOkHttp = true),
            ),
            errors = KomgaErrors(),
            deviceLabel = DeviceLabelProvider { formatDeviceLabel("Pixel 9") },
            revocation = KomgaRevocation(OkHttpClient(), KomgaJson),
            now = { Instant.parse("2026-11-29T15:00:00Z") },
            zone = { TimeZone.of("Europe/Paris") },
        )
    }

    @After
    fun tearDown() {
        server.close()
        elsewhere.close()
    }

    private fun savedPasted(key: String = Pasted, keyId: String = PastedId) =
        Session(url, Credential.ApiKey(key, keyId, ownedByApp = false), ann) to ServerKind.Komga

    @Test
    fun `a pasted key reads the account and saves a Komga profile with the key as the user's own`() =
        runBlocking<Unit> {
            server.enqueueJson(AnnJson)

            assertThat(signIn.signInWithKey(url, Pasted)).isEqualTo(ApiResult.Success(Unit))

            val account = server.takeRequest()
            assertThat(account.method).isEqualTo("GET")
            assertThat(account.pathText()).isEqualTo("/api/v2/users/me")
            assertThat(account.headers["X-API-Key"]).isEqualTo(Pasted)
            assertThat(account.headers["Authorization"]).isNull()
            assertThat(account.headers["Cookie"]).isNull()
            assertThat(account.headers["X-Auth-Token"]).isNull()
            assertThat(server.requestCount).isEqualTo(1)
            assertThat(store.saved).containsExactly(savedPasted())
            assertThat((store.saved.single().first.credential as Credential.ApiKey).ownedByApp).isFalse()
            assertThat(store.saved.toString()).doesNotContain(Pasted)
        }

    @Test
    fun `a key pasted with spaces or a line break around it is taken without them`() = runBlocking<Unit> {
        server.enqueueJson(AnnJson)

        assertThat(signIn.signInWithKey(url, "  $Pasted\n")).isEqualTo(ApiResult.Success(Unit))

        assertThat(server.takeRequest().headers["X-API-Key"]).isEqualTo(Pasted)
        assertThat(store.saved).containsExactly(savedPasted())
    }

    @Test
    fun `no key at all is a key refused, and nothing is sent`() = runBlocking {
        assertThat(signIn.signInWithKey(url, "")).isEqualTo(ApiResult.Failure(ApiError.KeyRefused))
        assertThat(signIn.signInWithKey(url, " \n\t")).isEqualTo(ApiResult.Failure(ApiError.KeyRefused))

        assertThat(server.requestCount).isEqualTo(0)
        assertThat(store.saved).isEmpty()
    }

    @Test
    fun `a key that holds a line break, a space or a letter no key has is a key refused, and nothing is sent`() =
        runBlocking {
            val broken = listOf("p45t3d-k3y\n-us3r", "p45t3d-k3y -us3r", "p45t3d-clé", "k3y\u007F", "k\te")

            broken.forEach { key ->
                assertThat(signIn.signInWithKey(url, key)).isEqualTo(ApiResult.Failure(ApiError.KeyRefused))
            }

            assertThat(server.requestCount).isEqualTo(0)
            assertThat(store.saved).isEmpty()
        }

    @Test
    fun `a key the server does not know is a key refused, and nothing is saved`() = runBlocking {
        server.enqueueChallenge()

        assertThat(signIn.signInWithKey(url, Pasted)).isEqualTo(ApiResult.Failure(ApiError.KeyRefused))
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(store.saved).isEmpty()
    }

    @Test
    fun `rate limiting and server errors are reported as such, and nothing is saved`() = runBlocking {
        server.enqueue(MockResponse(code = 429))
        assertThat(signIn.signInWithKey(url, Pasted)).isEqualTo(ApiResult.Failure(ApiError.TooManyAttempts))

        server.enqueue(MockResponse(code = 500))
        assertThat(signIn.signInWithKey(url, Pasted)).isEqualTo(ApiResult.Failure(ApiError.ServerFailed))

        assertThat(store.saved).isEmpty()
    }

    @Test
    fun `a pasted key is never carried across a redirect to another server`() = runBlocking<Unit> {
        elsewhere.start()
        server.enqueue(
            MockResponse(code = 307, headers = headersOf("Location", elsewhere.url("/api/v2/users/me").toString())),
        )
        elsewhere.enqueueChallenge()

        assertThat(signIn.signInWithKey(url, Pasted)).isEqualTo(ApiResult.Failure(ApiError.KeyRefused))

        assertThat(server.takeRequest().headers["X-API-Key"]).isEqualTo(Pasted)
        assertThat(elsewhere.takeRequest().headers["X-API-Key"]).isNull()
    }

    @Test
    fun `pasting the very key the app had made keeps it as the app's own and revokes nothing`() = runBlocking<Unit> {
        val own = Credential.ApiKey(TheKey, TheKeyId, ownedByApp = true)
        store.replaced = ReplacedSession(own, refused = false)
        server.enqueueJson(AnnJson)

        assertThat(signIn.signInWithKey(url, TheKey)).isEqualTo(ApiResult.Success(Unit))

        assertThat(server.requestCount).isEqualTo(1)
        val held = store.saved.last().first.credential as Credential.ApiKey
        assertThat(held).isEqualTo(own)
        assertThat(held.ownedByApp).isTrue()
    }

    @Test
    fun `replacing an app-owned key with a pasted key revokes the old key using the pasted one`() = runBlocking<Unit> {
        val old = Credential.ApiKey("0ld-k3y", "0LD1D", ownedByApp = true)
        store.replaced = ReplacedSession(old, refused = true)
        server.enqueueJson(AnnJson)
        server.enqueueNoContent()

        assertThat(signIn.signInWithKey(url, Pasted)).isEqualTo(ApiResult.Success(Unit))

        server.takeRequest()
        val revoke = server.takeRequest()
        assertThat(revoke.method).isEqualTo("DELETE")
        assertThat(revoke.pathText()).isEqualTo("/api/v2/users/me/api-keys/${old.keyId}")
        assertThat(revoke.headers["X-API-Key"]).isEqualTo(Pasted)
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `replacing a pasted key with another pasted key leaves the old one untouched on the server`() =
        runBlocking<Unit> {
            val old = Credential.ApiKey("an0th3r-p45t3d-k3y", pastedKeyId("an0th3r-p45t3d-k3y"), ownedByApp = false)
            store.replaced = ReplacedSession(old, refused = false)
            server.enqueueJson(AnnJson)

            assertThat(signIn.signInWithKey(url, Pasted)).isEqualTo(ApiResult.Success(Unit))

            assertThat(server.requestCount).isEqualTo(1)
            val saved = store.saved.single().first.credential as Credential.ApiKey
            assertThat(saved.isSameSignIn(old)).isFalse()
            assertThat(saved.ownedByApp).isFalse()
        }

    @Test
    fun `a failed save of a pasted key sends no revocation`() = runBlocking {
        store.failSaves = true
        server.enqueueJson(AnnJson)

        assertThat(signIn.signInWithKey(url, Pasted)).isInstanceOf(ApiResult.Failure::class.java)

        assertThat(server.requestCount).isEqualTo(1)
        assertThat(store.saved).isEmpty()
    }
}
