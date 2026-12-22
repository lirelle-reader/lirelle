package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.network.RenewalOutcome
import app.tfdn.lirelle.core.network.SourceTokenRenewer
import app.tfdn.lirelle.core.network.neverReachedServer
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.source.bookorbit.network.dto.RefreshDto
import app.tfdn.lirelle.source.bookorbit.network.dto.RefreshRequest
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okio.IOException

/**
 * Retry policy for silent BookOrbit token renewals within the server's 30 s replay grace window.
 */
internal class BookOrbitRenewalRetry(
    val pausesMs: List<Long> = DefaultPausesMs,
    val withinMs: Long = DefaultWithinMs,
    val elapsed: () -> Long = DefaultElapsed,
    val pause: suspend (Long) -> Unit = { delay(it) },
)

private val MonotonicStart = TimeSource.Monotonic.markNow()
private val DefaultElapsed: () -> Long = { MonotonicStart.elapsedNow().inWholeMilliseconds }
private val DefaultPausesMs = listOf(1_000L, 3_000L, 6_000L)
private const val DefaultWithinMs = 25_000L
private const val Unauthorized = 401

/**
 * Silent [SourceTokenRenewer] for sleeping BookOrbit profiles.
 *
 * Uses the same bounded replay retry within BookOrbit's 30 s grace window and [NonCancellable] persistence
 * guarantees as the active profile's token refresher.
 */
internal class BookOrbitTokenRenewer(
    private val store: ProfileStore,
    private val publicApi: ApiProvider<PublicApi>,
    private val retry: BookOrbitRenewalRetry = BookOrbitRenewalRetry(),
) : SourceTokenRenewer {

    override suspend fun renew(profile: Profile): RenewalOutcome {
        val current = profile.session.credential as? Credential.SessionTokens
            ?: return RenewalOutcome.TransientFailure
        return withContext(NonCancellable) {
            renewWithRetry(profile.id, profile.session.serverUrl, current)
        }
    }

    private suspend fun renewWithRetry(
        profileId: String,
        serverUrl: String,
        current: Credential.SessionTokens,
    ): RenewalOutcome {
        val started = retry.elapsed()
        var retries = 0
        while (true) {
            val failure = try {
                return attempt(profileId, serverUrl, current)
            } catch (failure: IOException) {
                failure
            }
            val pause = retry.pausesMs.getOrNull(retries++)
                ?.takeIf { retry.elapsed() - started + it <= retry.withinMs }
            val stillSameSignIn = store.profile(profileId)?.session?.credential?.isSameSignIn(current) == true
            if (pause == null || failure.neverReachedServer() || !stillSameSignIn) {
                return RenewalOutcome.TransientFailure
            }
            retry.pause(pause)
        }
    }

    private suspend fun attempt(
        profileId: String,
        serverUrl: String,
        current: Credential.SessionTokens,
    ): RenewalOutcome = try {
        val renewed = publicApi.forServer(serverUrl)
            .refresh(RefreshRequest(current.tokens.refreshToken))
            .toTokens(previous = current.tokens)
        val written = store.updateCredential(profileId, current.copy(tokens = renewed), replacing = current)
        if (written != null) RenewalOutcome.Renewed else RenewalOutcome.TransientFailure
    } catch (exception: BookOrbitHttpException) {
        if (exception.code != Unauthorized) {
            throw IOException("Token renewal failed with HTTP ${exception.code}", exception)
        }
        store.needSignIn(profileId, refused = current)
        RenewalOutcome.Refused
    } catch (exception: SerializationException) {
        throw IOException("Token renewal returned an unreadable answer", exception)
    } catch (exception: IllegalArgumentException) {
        throw IOException("Token renewal returned an unreadable expiry", exception)
    }

    private fun RefreshDto.toTokens(previous: Tokens) = Tokens(
        accessToken = accessToken,
        accessTokenExpiresAt = Instant.parse(accessTokenExpiresAt),
        refreshToken = refreshToken ?: previous.refreshToken,
        refreshTokenExpiresAt = refreshTokenExpiresAt?.let(Instant::parse) ?: previous.refreshTokenExpiresAt,
    )
}
