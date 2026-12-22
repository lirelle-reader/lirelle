package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.neverReachedServer
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsRefreshDto
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsRenewedDto
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okio.IOException

private const val ExpiryMarginSeconds = 60L
private const val Unauthorized = 401
private const val TooManyRequests = 429
private val ServerErrors = 500..599
private const val Authorization = "Authorization"
private const val BearerPrefix = "Bearer "

/**
 * iOS [IosSessionAuthorizer] for Audiobookshelf: attaches `Authorization: Bearer <accessToken>` and
 * serializes rotating refresh-token renewals behind a [Mutex], updating [ProfileSession] or marking it expired on 401.
 */
internal class AbsTokenRefresher(
    private val session: ProfileSession,
    private val api: AbsPublicApi,
    private val mutex: Mutex = Mutex(),
    private val now: () -> Instant,
) : IosSessionAuthorizer {
    private val failures = AbsRenewalFailures(now)

    override val serverUrl: String
        get() = session.session.value.serverUrl

    override suspend fun authHeader(): Pair<String, String> = freshTokens().bearer()

    override suspend fun onUnauthorized(sentHeaderValue: String?): Boolean {
        val rejected = sentHeaderValue?.removePrefix(BearerPrefix)
        freshTokens(rejectedAccessToken = rejected)
        return true
    }

    private fun Tokens.bearer(): Pair<String, String> = Authorization to (BearerPrefix + accessToken)

    suspend fun freshTokens(rejectedAccessToken: String? = null): Tokens {
        val arrival = failures.mark()
        return mutex.withLock {
            session.sync()
            val signInNeeded = session.signInNeeded.value
            val known = session.session.value
            val current = usable(known.credential, signInNeeded)
            val expiresSoon = current.tokens.accessTokenExpiresAt < now() + ExpiryMarginSeconds.seconds
            if (!expiresSoon && current.tokens.accessToken != rejectedAccessToken) return@withLock current.tokens
            if (!session.open) throw IOException("The profile is closed: its session is not renewed")
            failures.check(current, arrival)

            failures.remembering(current) {
                withContext(NonCancellable) { renew(known.serverUrl, current) }
            }
                ?: throw IOException("The server refused to renew the session: nothing is asked in its name")
        }
    }

    private suspend fun renew(serverUrl: String, current: Credential.RotatingTokens): Tokens? = try {
        attempt(serverUrl, current)
    } catch (failure: MayHaveRotated) {
        if (!session.open) throw failure
        attempt(serverUrl, current)
    }

    private suspend fun attempt(serverUrl: String, current: Credential.RotatingTokens): Tokens? {
        val answer = send(serverUrl, current.tokens.refreshToken)
        if (!answer.status.isSuccess()) return refused(answer.status.value, current)
        val renewed = readRenewed(answer).user.toTokens(previous = current.tokens)
        session.updateCredential(current.copy(tokens = renewed), replacing = current)
        return signedInSince(current) ?: renewed
    }

    private suspend fun send(serverUrl: String, refreshToken: String): HttpResponse = try {
        api.refresh(serverUrl, refreshToken)
    } catch (exception: IOException) {
        throw if (exception.neverReachedServer()) exception else MayHaveRotated("No answer to the renewal", exception)
    }

    private suspend fun refused(code: Int, current: Credential.RotatingTokens): Tokens? = when (code) {
        Unauthorized -> {
            session.expire(refused = current)
            signedInSince(current)
        }
        in ServerErrors -> throw MayHaveRotated("Token renewal failed with HTTP $code")
        TooManyRequests -> throw TooManyRenewals()
        else -> throw IOException("Token renewal failed with HTTP $code")
    }

    private fun signedInSince(asked: Credential.RotatingTokens): Tokens? {
        val signInNeeded = session.signInNeeded.value
        val held = session.session.value.credential as? Credential.RotatingTokens
        return held?.takeIf { !signInNeeded && !it.isSameSignIn(asked) }?.tokens
    }

    private fun AbsRenewedDto.toTokens(previous: Tokens): Tokens {
        val access = accessToken?.takeIf { it.isNotBlank() }
            ?: throw MayHaveRotated("Token renewal returned no access token")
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

private fun usable(credential: Credential, signInNeeded: Boolean): Credential.RotatingTokens {
    if (signInNeeded) throw IOException("The session needs a sign-in: nothing is asked in its name")
    return credential as? Credential.RotatingTokens
        ?: throw IOException("The session holds no Audiobookshelf tokens: nothing is asked in its name")
}

private suspend fun readRenewed(answer: HttpResponse): AbsRefreshDto = try {
    answer.bodyOrThrow()
} catch (exception: AbsHttpException) {
    throw MayHaveRotated("Token renewal returned no answer to read", exception)
} catch (exception: SerializationException) {
    throw MayHaveRotated("Token renewal returned an unreadable answer", exception)
} catch (exception: IOException) {
    throw MayHaveRotated("No answer to the renewal", exception)
}

private class MayHaveRotated(message: String, cause: Throwable? = null) : IOException(message, cause)
