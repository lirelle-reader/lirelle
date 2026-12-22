package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.RenewalOutcome
import app.tfdn.lirelle.core.network.SourceTokenRenewer
import app.tfdn.lirelle.core.network.neverReachedServer
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsRefreshDto
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsRenewedDto
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okio.IOException

private const val Unauthorized = 401
private val ServerErrors = 500..599

/**
 * Silent [SourceTokenRenewer] for sleeping Audiobookshelf profiles.
 *
 * Mirrors the active profile's `AbsTokenRefresher`: retries at most once when the first attempt may have rotated
 * the refresh token on the server (5xx, unreadable response, or dropped connection after reaching the server),
 * never retries on `neverReachedServer()` or 429, and persists rotated tokens under [NonCancellable].
 */
internal class AbsTokenRenewer(
    private val store: ProfileStore,
    private val api: AbsPublicApi,
    private val now: () -> Instant = Clock.System::now,
) : SourceTokenRenewer {

    override suspend fun renew(profile: Profile): RenewalOutcome {
        val current = profile.session.credential as? Credential.RotatingTokens
            ?: return RenewalOutcome.TransientFailure
        return withContext(NonCancellable) {
            renewOnceOrReplay(profile.id, profile.session.serverUrl, current)
        }
    }

    private suspend fun renewOnceOrReplay(
        profileId: String,
        serverUrl: String,
        current: Credential.RotatingTokens,
    ): RenewalOutcome = try {
        attempt(profileId, serverUrl, current)
    } catch (_: SilentMayHaveRotated) {
        val stillSameSignIn = store.profile(profileId)?.session?.credential?.isSameSignIn(current) == true
        if (!stillSameSignIn) return RenewalOutcome.TransientFailure
        try {
            attempt(profileId, serverUrl, current)
        } catch (_: IOException) {
            RenewalOutcome.TransientFailure
        }
    } catch (_: IOException) {
        RenewalOutcome.TransientFailure
    }

    private suspend fun attempt(
        profileId: String,
        serverUrl: String,
        current: Credential.RotatingTokens,
    ): RenewalOutcome {
        val answer = send(serverUrl, current.tokens.refreshToken)
        if (!answer.status.isSuccess()) return refused(profileId, answer.status.value, current)
        val renewed = readRenewed(answer).user.toTokens(previous = current.tokens)
        val written = store.updateCredential(profileId, current.copy(tokens = renewed), replacing = current)
        return if (written != null) RenewalOutcome.Renewed else RenewalOutcome.TransientFailure
    }

    private suspend fun send(serverUrl: String, refreshToken: String): HttpResponse = try {
        api.refresh(serverUrl, refreshToken)
    } catch (exception: IOException) {
        throw if (exception.neverReachedServer()) {
            exception
        } else {
            SilentMayHaveRotated("No answer to the renewal", exception)
        }
    }

    private suspend fun refused(
        profileId: String,
        code: Int,
        current: Credential.RotatingTokens,
    ): RenewalOutcome = when (code) {
        Unauthorized -> {
            store.needSignIn(profileId, refused = current)
            RenewalOutcome.Refused
        }
        in ServerErrors -> throw SilentMayHaveRotated("Token renewal failed with HTTP $code")
        else -> RenewalOutcome.TransientFailure
    }

    private fun AbsRenewedDto.toTokens(previous: Tokens): Tokens {
        val access = accessToken?.takeIf { it.isNotBlank() }
            ?: throw SilentMayHaveRotated("Token renewal returned no access token")
        val at = now()
        val refresh = refreshToken?.takeIf { it.isNotBlank() }
        return Tokens(
            accessToken = access,
            accessTokenExpiresAt = AbsJwt.accessExpiry(access, at),
            refreshToken = refresh ?: previous.refreshToken,
            refreshTokenExpiresAt = refresh?.let { AbsJwt.refreshExpiry(it, at) } ?: previous.refreshTokenExpiresAt,
        )
    }
}

private suspend fun readRenewed(answer: HttpResponse): AbsRefreshDto = try {
    answer.bodyOrThrow()
} catch (exception: AbsHttpException) {
    throw SilentMayHaveRotated("Token renewal returned no answer to read", exception)
} catch (exception: SerializationException) {
    throw SilentMayHaveRotated("Token renewal returned an unreadable answer", exception)
} catch (exception: IOException) {
    throw SilentMayHaveRotated("No answer to the renewal", exception)
}

private class SilentMayHaveRotated(message: String, cause: Throwable? = null) : IOException(message, cause)
