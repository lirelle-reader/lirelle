package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.neverReachedServer
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.source.bookorbit.network.dto.RefreshDto
import app.tfdn.lirelle.source.bookorbit.network.dto.RefreshRequest
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okio.IOException

/**
 * Retry policy for BookOrbit token renewals whose answer did not arrive within the server's 30 s replay grace.
 */
internal class IosRefreshRetry(
    val pausesMs: List<Long> = DefaultPausesMs,
    val withinMs: Long = DefaultWithinMs,
    val elapsed: () -> Long = DefaultElapsed,
    val pause: suspend (Long) -> Unit = { delay(it) },
)

private val MonotonicStart = TimeSource.Monotonic.markNow()
private val DefaultElapsed: () -> Long = { MonotonicStart.elapsedNow().inWholeMilliseconds }
private val DefaultPausesMs = listOf(1_000L, 3_000L, 6_000L)
private const val DefaultWithinMs = 25_000L

/**
 * iOS [IosSessionAuthorizer] for BookOrbit: attaches `Authorization: Bearer <accessToken>` and
 * serializes token refreshes behind a [Mutex], updating [ProfileSession] or marking it expired on 401.
 */
internal class BookOrbitTokenRefresher(
    private val session: ProfileSession,
    private val publicApi: ApiProvider<PublicApi>,
    private val retry: IosRefreshRetry = IosRefreshRetry(),
    private val mutex: Mutex = Mutex(),
    private val now: () -> Instant,
) : IosSessionAuthorizer {

    override val serverUrl: String
        get() = session.session.value.serverUrl

    override suspend fun authHeader(): Pair<String, String> = freshTokens().bearer()

    override suspend fun onUnauthorized(sentHeaderValue: String?): Boolean {
        val rejected = sentHeaderValue?.removePrefix(BearerPrefix)
        freshTokens(rejectedAccessToken = rejected)
        return true
    }

    private fun Tokens.bearer(): Pair<String, String> = Authorization to (BearerPrefix + accessToken)

    suspend fun freshTokens(rejectedAccessToken: String? = null): Tokens = mutex.withLock {
        session.sync()
        val signInNeeded = session.signInNeeded.value
        val known = session.session.value
        if (signInNeeded) throw IOException("The session needs a sign-in: nothing is asked in its name")
        val current = known.credential as? Credential.SessionTokens
            ?: throw IOException("The session holds no BookOrbit tokens: nothing is asked in its name")
        val expiresSoon = current.tokens.accessTokenExpiresAt < now() + ExpiryMarginSeconds.seconds
        if (!expiresSoon && current.tokens.accessToken != rejectedAccessToken) return@withLock current.tokens
        if (!session.open) throw IOException("The profile is closed: its session is not renewed")

        withContext(NonCancellable) { renew(known.serverUrl, current) }
            ?: throw IOException("The server refused to renew the session: nothing is asked in its name")
    }

    private suspend fun renew(serverUrl: String, current: Credential.SessionTokens): Tokens? {
        val started = retry.elapsed()
        var retries = 0
        while (true) {
            val failure = try {
                return attempt(serverUrl, current)
            } catch (failure: IOException) {
                failure
            }
            val pause = retry.pausesMs.getOrNull(retries++)
                ?.takeIf { retry.elapsed() - started + it <= retry.withinMs }
            if (pause == null || failure.neverReachedServer() || !session.open) throw failure
            retry.pause(pause)
        }
    }

    private suspend fun attempt(serverUrl: String, current: Credential.SessionTokens): Tokens? = try {
        val renewed = publicApi.forServer(serverUrl)
            .refresh(RefreshRequest(current.tokens.refreshToken))
            .toTokens(previous = current.tokens)
        session.updateCredential(current.copy(tokens = renewed), replacing = current)
        signedInSince(current) ?: renewed
    } catch (exception: BookOrbitHttpException) {
        if (exception.code != Unauthorized) {
            throw IOException("Token renewal failed with HTTP ${exception.code}", exception)
        }
        session.expire(refused = current)
        signedInSince(current)
    } catch (exception: SerializationException) {
        throw IOException("Token renewal returned an unreadable answer", exception)
    } catch (exception: IllegalArgumentException) {
        throw IOException("Token renewal returned an unreadable expiry", exception)
    }

    private fun signedInSince(asked: Credential.SessionTokens): Tokens? {
        val signInNeeded = session.signInNeeded.value
        val held = session.session.value.credential as? Credential.SessionTokens
        return held?.takeIf { !signInNeeded && !it.isSameSignIn(asked) }?.tokens
    }

    private fun RefreshDto.toTokens(previous: Tokens) = Tokens(
        accessToken = accessToken,
        accessTokenExpiresAt = Instant.parse(accessTokenExpiresAt),
        refreshToken = refreshToken ?: previous.refreshToken,
        refreshTokenExpiresAt = refreshTokenExpiresAt?.let(Instant::parse) ?: previous.refreshTokenExpiresAt,
    )

    private companion object {
        const val ExpiryMarginSeconds = 60L
        const val Unauthorized = 401
        const val Authorization = "Authorization"
        const val BearerPrefix = "Bearer "
    }
}
