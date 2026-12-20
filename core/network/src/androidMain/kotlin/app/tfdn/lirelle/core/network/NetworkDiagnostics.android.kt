package app.tfdn.lirelle.core.network

import android.util.Log
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import okhttp3.Interceptor
import okhttp3.Response
import okio.IOException

/** How deep the causes of a failure are listed. */
private const val CausesListed = 8

/** How deep the causes of a failure are looked through for a connection that could not be made. */
private const val CauseDepth = 8

actual fun Throwable.neverReachedServer(): Boolean = generateSequence(this) { it.cause }.take(CauseDepth).any {
    it is UnknownHostException || it is ConnectException || it is NoRouteToHostException ||
        it is SSLHandshakeException ||
        (it is SocketTimeoutException && it.message?.contains("connect", ignoreCase = true) == true)
}

actual fun Throwable.isTransportFailure(): Boolean =
    this is IOException || this is HttpRequestTimeoutException || neverReachedServer()

actual val PlatformNetworkLog: NetworkLog = NetworkLog { Log.w("Network", it) }

actual fun Throwable.diagnosis(): String {
    val causes = generateSequence(cause) { it.cause }.take(CausesListed).map { it.javaClass.simpleName }.toList()
    val text = message?.substringBefore('?')
    return "${javaClass.simpleName}: $text, causes $causes"
}

/**
 * Tells [log] of each request whose sending failed (its method and path, never its query: search terms
 * are the user's), with the failure, then lets the failure go on as it was.
 */
class FailureLoggingInterceptor(private val log: () -> NetworkLog = { NetworkDiagnostics.log }) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        try {
            return chain.proceed(request)
        } catch (failure: IOException) {
            log().warn("${request.method} ${request.url.encodedPath} failed: ${failure.diagnosis()}")
            throw failure
        }
    }
}
