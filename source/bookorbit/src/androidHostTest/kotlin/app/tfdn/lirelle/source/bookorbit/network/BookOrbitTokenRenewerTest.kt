package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.network.RenewalOutcome
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.UserProfile
import app.tfdn.lirelle.core.session.profile.ProfileRefreshLocks
import app.tfdn.lirelle.core.session.profile.StoreProfileSession
import app.tfdn.lirelle.source.bookorbit.network.testing.TestNow
import app.tfdn.lirelle.source.bookorbit.network.testing.enqueueFixture
import app.tfdn.lirelle.source.bookorbit.network.testing.enqueueJson
import app.tfdn.lirelle.source.bookorbit.network.testing.serverUrl
import app.tfdn.lirelle.source.bookorbit.network.testing.testSession
import app.tfdn.lirelle.source.bookorbit.network.testing.testTokens
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class BookOrbitTokenRenewerTest {

    private val server = MockWebServer()
    private val noWaitRetry = BookOrbitRenewalRetry(
        pausesMs = listOf(0L),
        withinMs = 25_000L,
        elapsed = { 0L },
        pause = {},
    )

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `updates stored credential and returns Renewed on 200`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryProfileStore(profile)
        val renewer = BookOrbitTokenRenewer(
            store,
            ApiProvider(OkHttpClient(), ApiJson, create = ::PublicApi),
            noWaitRetry,
        )
        server.enqueueFixture("refresh.json")

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.Renewed)
        val updated = store.profile(profile.id)!!
        val tokens = (updated.session.credential as Credential.SessionTokens).tokens
        assertThat(tokens.accessToken).isEqualTo("access-2")
        assertThat(updated.signInNeeded).isFalse()
    }

    @Test
    fun `marks profile signInNeeded and returns Refused on 401`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryProfileStore(profile)
        val renewer = BookOrbitTokenRenewer(
            store,
            ApiProvider(OkHttpClient(), ApiJson, create = ::PublicApi),
            noWaitRetry,
        )
        server.enqueueJson("""{"statusCode":401,"message":"Unauthorized"}""", code = 401)

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.Refused)
        assertThat(store.profile(profile.id)?.signInNeeded).isTrue()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `retries once within grace window on 500 and succeeds`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryProfileStore(profile)
        val renewer = BookOrbitTokenRenewer(
            store,
            ApiProvider(OkHttpClient(), ApiJson, create = ::PublicApi),
            noWaitRetry,
        )
        server.enqueue(MockResponse(code = 500, body = "{}"))
        server.enqueueFixture("refresh.json")

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.Renewed)
        assertThat(server.requestCount).isEqualTo(2)
        assertThat(store.profile(profile.id)?.signInNeeded).isFalse()
    }

    @Test
    fun `returns TransientFailure without retrying when the server is unreachable`() = runBlocking {
        val unreachableUrl = server.serverUrl
        server.close()
        val profile = sleepingProfile(serverUrl = unreachableUrl)
        val store = InMemoryProfileStore(profile)
        val pauses = mutableListOf<Long>()
        val retry = BookOrbitRenewalRetry(
            pausesMs = listOf(100L, 200L),
            withinMs = 25_000L,
            elapsed = { 0L },
            pause = { pauses += it },
        )
        val renewer = BookOrbitTokenRenewer(store, ApiProvider(OkHttpClient(), ApiJson, create = ::PublicApi), retry)

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.TransientFailure)
        assertThat(pauses).isEmpty()
        assertThat(store.profile(profile.id)?.signInNeeded).isFalse()
    }

    @Test
    fun `returns TransientFailure when the profile was removed before persisting`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryProfileStore(profile)
        store.removeSleeping(profile.id)
        val renewer = BookOrbitTokenRenewer(
            store,
            ApiProvider(OkHttpClient(), ApiJson, create = ::PublicApi),
            noWaitRetry,
        )
        server.enqueueFixture("refresh.json")

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.TransientFailure)
    }

    @Test
    fun `stops retrying on 500 when the profile was removed`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryProfileStore(profile)
        store.removeSleeping(profile.id)
        val renewer = BookOrbitTokenRenewer(
            store,
            ApiProvider(OkHttpClient(), ApiJson, create = ::PublicApi),
            noWaitRetry,
        )
        server.enqueue(MockResponse(code = 500, body = "{}"))

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.TransientFailure)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `active TokenRefresher sharing lock sees tokens written by silent renewal without refreshing again`() =
        runBlocking {
            val profile = sleepingProfile()
            val store = InMemoryProfileStore(profile)
            val locks = ProfileRefreshLocks()
            val publicApi = ApiProvider(OkHttpClient(), ApiJson, create = ::PublicApi)
            val renewer = BookOrbitTokenRenewer(store, publicApi, noWaitRetry)
            server.enqueueFixture("refresh.json")

            // Profile opens with stale tokens just as silent renewal holds the lock.
            store.switchTo(profile.id)
            val sessionScope = CoroutineScope(SupervisorJob())
            try {
                val activeSession = StoreProfileSession(profile, store, sessionScope)
                val activeRefresher = TokenRefresher(
                    session = activeSession,
                    publicApi = publicApi,
                    retry = RefreshRetry(pausesMs = emptyList()),
                    mutex = locks.lockFor(profile.id),
                    now = { TestNow },
                )

                val lock = locks.lockFor(profile.id)
                val silent = async {
                    lock.withLock { renewer.renew(profile) }
                }
                val active = async {
                    activeRefresher.freshTokens()
                }

                assertThat(silent.await()).isEqualTo(RenewalOutcome.Renewed)
                assertThat(active.await()?.accessToken).isEqualTo("access-2")
                assertThat(server.requestCount).isEqualTo(1)
            } finally {
                sessionScope.cancel()
            }
        }

    private fun sleepingProfile(serverUrl: String = server.serverUrl) = Profile(
        id = "bo-sleep",
        kind = ServerKind.BookOrbit,
        session = testSession(
            serverUrl = serverUrl,
            tokens = testTokens(accessTokenExpiresAt = TestNow - 1.hours),
        ),
    )
}

private class InMemoryProfileStore(initial: Profile) : ProfileStore {
    private val map = linkedMapOf(initial.id to initial)
    private val mutableCurrent = MutableStateFlow<Profile?>(null)
    private val mutableProfiles = MutableStateFlow(listOf(initial))

    override val current: StateFlow<Profile?> = mutableCurrent
    override val profiles: StateFlow<List<Profile>> = mutableProfiles

    override suspend fun load() = Unit
    override suspend fun profile(id: String): Profile? = map[id]

    override suspend fun updateCredential(id: String, credential: Credential, replacing: Credential): Profile? {
        val existing = map[id] ?: return null
        if (!existing.session.credential.isSameSignIn(replacing)) return null
        val updated = existing.copy(session = existing.session.copy(credential = credential))
        map[id] = updated
        publish()
        return updated
    }

    override suspend fun updateUser(id: String, user: UserProfile): Profile? = null

    override suspend fun switchTo(id: String) {
        mutableCurrent.value = map[id]
    }

    override suspend fun needSignIn(id: String, refused: Credential): Profile? {
        val existing = map[id] ?: return null
        if (!existing.session.credential.isSameSignIn(refused)) return null
        val updated = existing.copy(signInNeeded = true)
        map[id] = updated
        publish()
        return updated
    }

    override suspend fun removeSleeping(id: String): Boolean {
        val removed = map.remove(id) != null
        if (removed) publish()
        return removed
    }
    override suspend fun beingRemoved(): List<String> = emptyList()
    override suspend fun beingMoved(): List<String> = emptyList()
    override suspend fun forget(id: String) = Unit
    override suspend fun listedIds(): Set<String> = map.keys.toSet()

    private fun publish() {
        mutableProfiles.value = map.values.toList()
        mutableCurrent.value = mutableCurrent.value?.id?.let { map[it] }
    }
}
