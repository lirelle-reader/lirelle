package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.NetworkDiagnostics
import app.tfdn.lirelle.core.network.NetworkLog
import app.tfdn.lirelle.core.network.diagnosis
import app.tfdn.lirelle.core.network.isTransportFailure
import app.tfdn.lirelle.core.network.neverReachedServer
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

/** A non-2xx HTTP answer from Komga, carrying its status [code] for [KomgaErrors] and callers. */
internal class KomgaHttpException(val code: Int, message: String = "HTTP $code") : Exception(message)

/** Which kind of call failed: the same status means different things for each. */
internal enum class KomgaCall {
    /** Telling a Komga server from another: an answer that is not Komga's is no failure, a failing server is. */
    Probe,

    /** The account read with its email and password. */
    SignIn,

    /** The account read with a key the user pasted. */
    Key,

    /** The account read with the session a provider's sign-in opened in a WebView. */
    Session,

    /** The device's key made with the session of a sign-in. */
    Mint,

    /** A call made with the profile's key. */
    Authenticated,

    /**
     * A call made with the profile's key for the library's or the history's items. Komga refuses (403) an item the
     * account may not see (a library not shared with it, a content restriction): for the app, it is not there.
     */
    Content,

    /** A public call with no meaning of its own. */
    Other,
}

/**
 * Turns anything a call to Komga can throw into the [ApiError] the screens show. Komga's refusals say little in
 * their body (`{status, error, message}`, the message a code): the status says what happened. Why a call could
 * not reach the server is told to [log] (nowhere unless a debug build says so).
 */
internal class KomgaErrors(private val log: () -> NetworkLog = { NetworkDiagnostics.log }) {

    @Suppress("TooGenericExceptionCaught") // Whatever a call throws becomes an answer; a cancellation goes on.
    suspend fun <T> call(kind: KomgaCall, block: suspend () -> T): ApiResult<T> = try {
        ApiResult.Success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Exception) {
        val error = map(throwable, kind)
        val never = throwable.neverReachedServer()
        if (error == ApiError.ServerUnreachable) {
            log().warn("Unreachable (Komga $kind): ${throwable.diagnosis()}, never sent: $never")
        }
        if (never) ApiResult.Failure.neverSent(error) else ApiResult.Failure(error)
    }

    fun map(throwable: Throwable, kind: KomgaCall): ApiError = when {
        throwable is ApiErrorException -> throwable.error
        throwable is KomgaHttpException -> status(throwable.code, kind)
        throwable is SerializationException -> ApiError.Unexpected
        throwable.isTransportFailure() -> ApiError.ServerUnreachable
        else -> ApiError.Unexpected
    }

    /** What the status [code] of an answer to a call of [kind] means. */
    fun status(code: Int, kind: KomgaCall): ApiError = when {
        code == TooManyRequests -> ApiError.TooManyAttempts
        code in ServerErrors -> ApiError.ServerFailed
        code == Unauthorized -> unauthorized(kind)
        // A comment the account already gave a key (`ERR_1034`), an account that may not make keys,
        // or a provider session the server refused.
        kind in RefusalClientErrors && code in ClientErrors -> ApiError.SignInRefused
        kind in Keyed && isAbsent(code, kind) -> ApiError.NotFound
        else -> ApiError.Unexpected
    }

    private fun unauthorized(kind: KomgaCall): ApiError = when (kind) {
        KomgaCall.SignIn -> ApiError.InvalidCredentials
        KomgaCall.Key -> ApiError.KeyRefused
        KomgaCall.Mint, KomgaCall.Session -> ApiError.SignInRefused
        KomgaCall.Authenticated, KomgaCall.Content -> ApiError.SessionExpired
        KomgaCall.Probe, KomgaCall.Other -> ApiError.Unexpected
    }

    /** An item gone, or (for [KomgaCall.Content]) one the account may not see. */
    private fun isAbsent(code: Int, kind: KomgaCall): Boolean =
        code == NotFound || kind == KomgaCall.Content && code == Forbidden

    private companion object {
        val Keyed = setOf(KomgaCall.Authenticated, KomgaCall.Content)
        val RefusalClientErrors = setOf(KomgaCall.Mint, KomgaCall.Session)
        const val Unauthorized = 401
        const val Forbidden = 403
        const val NotFound = 404
        const val TooManyRequests = 429
        val ClientErrors = 400..499
        val ServerErrors = 500..599
    }
}
