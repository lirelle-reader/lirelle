package app.tfdn.lirelle.core.network

import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.core.session.profile.ProfileRefreshLocks
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Silently renews sleeping (inactive) profiles that authenticate with rotating sliding-window refresh tokens
 * (BookOrbit, Audiobookshelf) while the application is in the foreground.
 *
 * Never runs in the background: if the process was started without a UI (e.g. a playback service or Android Auto)
 * or after the app leaves the screen, [onNetworkAvailable] is a no-op and no network call is sent.
 *
 * Every renewal acquires [ProfileRefreshLocks.lockFor] for the profile so it can never race with a profile switch
 * and the newly opened profile's active token refresher.
 */
@OptIn(ExperimentalAtomicApi::class)
class SilentProfileRefresher(
    private val store: ProfileStore,
    private val locks: ProfileRefreshLocks,
    private val renewers: Map<ServerKind, SourceTokenRenewer>,
    private val now: () -> Instant = Clock.System::now,
    private val refreshWindow: Duration = DefaultRefreshWindow,
    private val successCooldown: Duration = DefaultSuccessCooldown,
    private val failureCooldown: Duration = DefaultFailureCooldown,
    private val networkRetryCooldown: Duration = DefaultNetworkRetryCooldown,
) {
    private data class Attempt(val at: Instant, val outcome: RenewalOutcome)

    @Volatile
    private var scope: CoroutineScope? = null

    @Volatile
    private var inFront: Boolean = false

    private val pending = AtomicInt(PendingNone)
    private val running = AtomicBoolean(false)
    private val attemptsLock = Mutex()
    private val lastAttempts = mutableMapOf<String, Attempt>()

    /** Binds the app-scoped [scope] used to run foreground sweeps. */
    fun start(scope: CoroutineScope) {
        this.scope = scope
        if (inFront) trigger(networkReturned = false)
    }

    /** The app came to the foreground: check sleeping profiles for upcoming refresh-token expiry. */
    fun onShown() {
        inFront = true
        trigger(networkReturned = false)
    }

    /** The app left the foreground: stop scheduling silent renewals until it returns. */
    fun onHidden() {
        inFront = false
    }

    /** The device regained connectivity: retry eligible sleeping profiles only if the app is in front. */
    fun onNetworkAvailable() {
        if (!inFront) return
        trigger(networkReturned = true)
    }

    private fun trigger(networkReturned: Boolean) {
        val activeScope = scope ?: return
        val bit = if (networkReturned) PendingNetwork else PendingForeground
        while (true) {
            val prev = pending.load()
            val next = prev or bit
            if (prev == next || pending.compareAndSet(prev, next)) break
        }
        if (running.compareAndSet(false, true)) {
            activeScope.launch { drain() }
        }
    }

    private suspend fun drain() {
        try {
            while (inFront) {
                val flags = pending.exchange(PendingNone)
                if (flags == PendingNone) break
                sweep(networkReturned = (flags and PendingNetwork) != 0)
            }
            if (!inFront) pending.store(PendingNone)
        } finally {
            running.store(false)
            // Re-check in case a trigger landed between the loop exit and clearing [running].
            if (inFront && pending.load() != PendingNone && running.compareAndSet(false, true)) {
                scope?.launch { drain() }
            }
        }
    }

    private suspend fun sweep(networkReturned: Boolean) {
        val currentId = store.current.value?.id
        val candidates = store.profiles.value
            .filter { it.id != currentId && !it.signInNeeded && it.kind in renewers }
        for (candidate in candidates) {
            if (!inFront) break
            renewIfEligible(candidate.id, networkReturned)
        }
    }

    private suspend fun renewIfEligible(profileId: String, networkReturned: Boolean) {
        locks.lockFor(profileId).withLock {
            if (!inFront) return
            val latest = store.profile(profileId) ?: return
            val at = now()
            if (!isEligible(latest, at, networkReturned)) return
            val target = renewers[latest.kind] ?: return
            val outcome = runRenewerSafely(target, latest)
            recordAttempt(profileId, now(), outcome)
        }
    }

    private suspend fun isEligible(profile: Profile, at: Instant, networkReturned: Boolean): Boolean {
        if (!profile.isDueForSilentRenewal(store.current.value?.id, at, refreshWindow)) return false
        val previous = attemptsLock.withLock { lastAttempts[profile.id] } ?: return true
        val cooldown = when (previous.outcome) {
            RenewalOutcome.Renewed -> successCooldown
            RenewalOutcome.TransientFailure -> if (networkReturned) networkRetryCooldown else failureCooldown
            RenewalOutcome.Refused -> return false
        }
        return at - previous.at >= cooldown
    }

    private suspend fun recordAttempt(profileId: String, at: Instant, outcome: RenewalOutcome) {
        attemptsLock.withLock {
            when (outcome) {
                RenewalOutcome.Refused -> lastAttempts.remove(profileId)
                RenewalOutcome.Renewed, RenewalOutcome.TransientFailure ->
                    lastAttempts[profileId] = Attempt(at, outcome)
            }
        }
    }

    companion object {
        /** Renew sleeping profiles once fewer than 5 days remain before refresh-token expiry. */
        val DefaultRefreshWindow: Duration = 5.days

        /** Guard against frequent refreshes on servers configured with a refresh TTL <= [DefaultRefreshWindow]. */
        val DefaultSuccessCooldown: Duration = 12.hours

        /** Minimum gap between retries on foreground events after a transient failure. */
        val DefaultFailureCooldown: Duration = 1.hours

        /** Short floor on connectivity callbacks after a transient failure to avoid callback bursts. */
        val DefaultNetworkRetryCooldown: Duration = 5.minutes

        private const val PendingNone = 0
        private const val PendingForeground = 1
        private const val PendingNetwork = 2
    }
}

@Suppress("TooGenericExceptionCaught")
private suspend fun runRenewerSafely(renewer: SourceTokenRenewer, profile: Profile): RenewalOutcome = try {
    renewer.renew(profile)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    RenewalOutcome.TransientFailure
}

private fun Profile.isDueForSilentRenewal(
    currentId: String?,
    at: Instant,
    refreshWindow: Duration,
): Boolean {
    if (id == currentId || signInNeeded) return false
    val tokens = session.credential.rotatingTokensOrNull() ?: return false
    return tokens.refreshTokenExpiresAt < at + refreshWindow && tokens.accessTokenExpiresAt < at
}

private fun Credential.rotatingTokensOrNull(): Tokens? = when (this) {
    is Credential.SessionTokens -> tokens
    is Credential.RotatingTokens -> tokens
    is Credential.ApiKey -> null
}
