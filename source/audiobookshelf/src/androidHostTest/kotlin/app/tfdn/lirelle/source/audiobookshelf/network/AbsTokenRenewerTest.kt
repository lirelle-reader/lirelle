package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.RenewalOutcome
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.core.session.UserProfile
import app.tfdn.lirelle.source.audiobookshelf.testing.RefreshExpiry
import app.tfdn.lirelle.source.audiobookshelf.testing.RenewedAccess
import app.tfdn.lirelle.source.audiobookshelf.testing.RenewedRefresh
import app.tfdn.lirelle.source.audiobookshelf.testing.SignedInAt
import app.tfdn.lirelle.source.audiobookshelf.testing.TheSignInId
import app.tfdn.lirelle.source.audiobookshelf.testing.enqueueJson
import app.tfdn.lirelle.source.audiobookshelf.testing.enqueueRefusal
import app.tfdn.lirelle.source.audiobookshelf.testing.refreshJson
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class AbsTokenRenewerTest {

    private val server = MockWebServer()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `updates stored rotating tokens and returns Renewed on 200`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryAbsProfileStore(profile)
        val renewer = AbsTokenRenewer(store, absRefreshApi(OkHttpClient())) { SignedInAt }
        server.enqueueJson(refreshJson())

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.Renewed)
        val updated = store.profile(profile.id)!!
        val rotating = updated.session.credential as Credential.RotatingTokens
        assertThat(rotating.tokens.accessToken).isEqualTo(RenewedAccess)
        assertThat(rotating.tokens.refreshToken).isEqualTo(RenewedRefresh)
        assertThat(updated.signInNeeded).isFalse()
    }

    @Test
    fun `marks profile signInNeeded and returns Refused on 401`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryAbsProfileStore(profile)
        val renewer = AbsTokenRenewer(store, absRefreshApi(OkHttpClient())) { SignedInAt }
        server.enqueueRefusal()

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.Refused)
        assertThat(store.profile(profile.id)?.signInNeeded).isTrue()
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `retries once on 500 and succeeds`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryAbsProfileStore(profile)
        val renewer = AbsTokenRenewer(store, absRefreshApi(OkHttpClient())) { SignedInAt }
        server.enqueue(MockResponse(code = 500))
        server.enqueueJson(refreshJson())

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.Renewed)
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `does not retry on 429 and returns TransientFailure`() = runBlocking {
        val profile = sleepingProfile()
        val store = InMemoryAbsProfileStore(profile)
        val renewer = AbsTokenRenewer(store, absRefreshApi(OkHttpClient())) { SignedInAt }
        server.enqueue(MockResponse(code = 429))

        val outcome = renewer.renew(profile)

        assertThat(outcome).isEqualTo(RenewalOutcome.TransientFailure)
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(store.profile(profile.id)?.signInNeeded).isFalse()
    }

    private fun sleepingProfile() = Profile(
        id = "abs-sleep",
        kind = ServerKind.Audiobookshelf,
        session = Session(
            serverUrl = server.url("/").toString().trimEnd('/'),
            credential = Credential.RotatingTokens(
                signInId = TheSignInId,
                tokens = Tokens(
                    accessToken = "access-1",
                    accessTokenExpiresAt = SignedInAt - 1.hours,
                    refreshToken = "refresh-1",
                    refreshTokenExpiresAt = RefreshExpiry,
                ),
            ),
            user = UserProfile(id = "u1", username = "listener", name = "Listener", email = null, canDownload = true),
        ),
    )
}

private class InMemoryAbsProfileStore(initial: Profile) : ProfileStore {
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

    override suspend fun removeSleeping(id: String): Boolean = false
    override suspend fun beingRemoved(): List<String> = emptyList()
    override suspend fun beingMoved(): List<String> = emptyList()
    override suspend fun forget(id: String) = Unit
    override suspend fun listedIds(): Set<String> = map.keys.toSet()

    private fun publish() {
        mutableProfiles.value = map.values.toList()
        mutableCurrent.value = mutableCurrent.value?.id?.let { map[it] }
    }
}
