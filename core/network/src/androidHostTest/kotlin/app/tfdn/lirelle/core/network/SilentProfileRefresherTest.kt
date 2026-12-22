package app.tfdn.lirelle.core.network

import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.core.session.UserProfile
import app.tfdn.lirelle.core.session.profile.ProfileRefreshLocks
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SilentProfileRefresherTest {

    private var clock = Instant.parse("2026-12-22T09:00:00Z")

    @Test
    fun `never sends a request when the app is not in front`() = runTest {
        val store = FakeProfileStore(
            current = komgaProfile("active"),
            sleeping = listOf(bookOrbitProfile("bo-1", refreshIn = 2.days, accessIn = (-1).hours)),
        )
        val calls = mutableListOf<String>()
        val refresher = refresher(store) {
            calls += it.id
            RenewalOutcome.Renewed
        }

        refresher.start(this)
        refresher.onNetworkAvailable()
        advanceUntilIdle()

        assertThat(calls).isEmpty()
    }

    @Test
    fun `renews eligible sleeping profiles on onShown and skips active, api-key, and signInNeeded`() = runTest {
        val store = FakeProfileStore(
            current = bookOrbitProfile("active-bo", refreshIn = 1.days, accessIn = (-1).hours),
            sleeping = listOf(
                bookOrbitProfile("bo-due", refreshIn = 4.days, accessIn = (-10).minutes),
                bookOrbitProfile("bo-fresh-refresh", refreshIn = 6.days, accessIn = (-1).hours),
                bookOrbitProfile("bo-fresh-access", refreshIn = 2.days, accessIn = 10.minutes),
                bookOrbitProfile("bo-expired", refreshIn = 1.days, accessIn = (-1).hours, signInNeeded = true),
                komgaProfile("komga-sleep"),
                absProfile("abs-due", refreshIn = 3.days, accessIn = (-1).hours),
            ),
        )
        val calls = mutableListOf<String>()
        val refresher = refresher(store) {
            calls += it.id
            RenewalOutcome.Renewed
        }

        refresher.start(this)
        refresher.onShown()
        advanceUntilIdle()

        assertThat(calls).containsExactly("bo-due", "abs-due").inOrder()
    }

    @Test
    fun `applies 12-hour success cooldown for servers with short refresh TTLs`() = runTest {
        val store = FakeProfileStore(
            current = komgaProfile("active"),
            sleeping = listOf(bookOrbitProfile("bo-short", refreshIn = 2.days, accessIn = (-1).hours)),
        )
        var calls = 0
        val refresher = refresher(store) {
            calls++
            RenewalOutcome.Renewed
        }

        refresher.start(this)
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)

        // Still inside the 12-hour cooldown: even if refresh TTL remained <= 5 days, no second call yet.
        clock += 6.hours
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)

        // Past the 12-hour cooldown: eligible again.
        clock += 7.hours
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(2)
    }

    @Test
    fun `applies failure cooldown on onShown and shorter retry cooldown on onNetworkAvailable`() = runTest {
        val store = FakeProfileStore(
            current = komgaProfile("active"),
            sleeping = listOf(bookOrbitProfile("bo-1", refreshIn = 2.days, accessIn = (-1).hours)),
        )
        var calls = 0
        val refresher = refresher(store) {
            calls++
            RenewalOutcome.TransientFailure
        }

        refresher.start(this)
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)

        // 2 minutes later: both onShown and onNetworkAvailable are throttled.
        clock += 2.minutes
        refresher.onShown()
        refresher.onNetworkAvailable()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)

        // 4 more minutes later (6 min total): onShown still throttled (1h), but onNetworkAvailable retries (5m).
        clock += 4.minutes
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)

        refresher.onNetworkAvailable()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(2)

        // 1 hour later: onShown retries again.
        clock += 1.hours
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(3)
    }

    @Test
    fun `stops retrying a profile once the server refuses it with 401`() = runTest {
        val store = FakeProfileStore(
            current = komgaProfile("active"),
            sleeping = listOf(bookOrbitProfile("bo-1", refreshIn = 2.days, accessIn = (-1).hours)),
        )
        var calls = 0
        val refresher = refresher(store) { profile ->
            calls++
            store.needSignIn(profile.id, profile.session.credential)
            RenewalOutcome.Refused
        }

        refresher.start(this)
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)

        clock += 24.hours
        refresher.onShown()
        refresher.onNetworkAvailable()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)
    }

    @Test
    fun `re-checks profile state under the per-profile lock and skips if it became active meanwhile`() = runTest {
        val store = FakeProfileStore(
            current = komgaProfile("active"),
            sleeping = listOf(bookOrbitProfile("bo-1", refreshIn = 2.days, accessIn = (-1).hours)),
        )
        val locks = ProfileRefreshLocks()
        var calls = 0
        val refresher = refresher(store, locks = locks) {
            calls++
            RenewalOutcome.Renewed
        }

        val lockHeld = CompletableDeferred<Unit>()
        locks.lockFor("bo-1").withLock {
            refresher.start(this)
            refresher.onShown()
            advanceUntilIdle()
            // Switch to bo-1 while the silent refresher is waiting on its lock.
            store.switchTo("bo-1")
            lockHeld.complete(Unit)
        }
        lockHeld.await()
        advanceUntilIdle()

        assertThat(calls).isEqualTo(0)
    }

    @Test
    fun `onHidden prevents further renewals on onNetworkAvailable until onShown is called again`() = runTest {
        val store = FakeProfileStore(
            current = komgaProfile("active"),
            sleeping = listOf(bookOrbitProfile("bo-1", refreshIn = 2.days, accessIn = (-1).hours)),
        )
        var calls = 0
        val refresher = refresher(store) {
            calls++
            RenewalOutcome.TransientFailure
        }

        refresher.start(this)
        refresher.onShown()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)

        refresher.onHidden()
        clock += 10.minutes
        refresher.onNetworkAvailable()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)
    }

    private fun refresher(
        store: ProfileStore,
        locks: ProfileRefreshLocks = ProfileRefreshLocks(),
        onRenew: suspend (Profile) -> RenewalOutcome,
    ): SilentProfileRefresher {
        val renewer = SourceTokenRenewer { onRenew(it) }
        return SilentProfileRefresher(
            store = store,
            locks = locks,
            renewers = mapOf(
                ServerKind.BookOrbit to renewer,
                ServerKind.Audiobookshelf to renewer,
            ),
            now = { clock },
        )
    }

    private fun bookOrbitProfile(
        id: String,
        refreshIn: kotlin.time.Duration,
        accessIn: kotlin.time.Duration,
        signInNeeded: Boolean = false,
    ) = Profile(
        id = id,
        kind = ServerKind.BookOrbit,
        session = Session(
            serverUrl = "https://books.example",
            credential = Credential.SessionTokens(
                sessionId = 42L,
                tokens = Tokens(
                    accessToken = "access-$id",
                    accessTokenExpiresAt = clock + accessIn,
                    refreshToken = "refresh-$id",
                    refreshTokenExpiresAt = clock + refreshIn,
                ),
            ),
            user = UserProfile(id = "1", username = "reader", name = "Reader", email = null, canDownload = true),
        ),
        signInNeeded = signInNeeded,
    )

    private fun absProfile(
        id: String,
        refreshIn: kotlin.time.Duration,
        accessIn: kotlin.time.Duration,
    ) = Profile(
        id = id,
        kind = ServerKind.Audiobookshelf,
        session = Session(
            serverUrl = "https://abs.example",
            credential = Credential.RotatingTokens(
                signInId = "signin-$id",
                tokens = Tokens(
                    accessToken = "access-$id",
                    accessTokenExpiresAt = clock + accessIn,
                    refreshToken = "refresh-$id",
                    refreshTokenExpiresAt = clock + refreshIn,
                ),
            ),
            user = UserProfile(id = "u1", username = "listener", name = "Listener", email = null, canDownload = true),
        ),
    )

    private fun komgaProfile(id: String) = Profile(
        id = id,
        kind = ServerKind.Komga,
        session = Session(
            serverUrl = "https://komga.example",
            credential = Credential.ApiKey(key = "komga-key", keyId = "key-1"),
            user = UserProfile(id = "k1", username = "comics", name = "Comics", email = null, canDownload = true),
        ),
    )
}

private class FakeProfileStore(
    current: Profile?,
    sleeping: List<Profile>,
) : ProfileStore {
    private val map = linkedMapOf<String, Profile>().apply {
        if (current != null) put(current.id, current)
        sleeping.forEach { put(it.id, it) }
    }
    private val mutableCurrent = MutableStateFlow(current)
    private val mutableProfiles = MutableStateFlow(map.values.toList())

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
        val target = map[id] ?: return
        mutableCurrent.value = target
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
        if (mutableCurrent.value?.id == id) return false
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
