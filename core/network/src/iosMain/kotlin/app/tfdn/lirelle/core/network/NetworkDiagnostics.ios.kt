package app.tfdn.lirelle.core.network

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.io.IOException as KotlinxIOException
import okio.IOException as OkioIOException
import platform.Foundation.NSLog
import platform.Foundation.NSURLErrorCannotConnectToHost
import platform.Foundation.NSURLErrorCannotFindHost
import platform.Foundation.NSURLErrorDNSLookupFailed
import platform.Foundation.NSURLErrorNotConnectedToInternet
import platform.Foundation.NSURLErrorSecureConnectionFailed
import platform.Foundation.NSURLErrorServerCertificateHasBadDate
import platform.Foundation.NSURLErrorServerCertificateHasUnknownRoot
import platform.Foundation.NSURLErrorServerCertificateNotYetValid
import platform.Foundation.NSURLErrorServerCertificateUntrusted

private const val CausesListed = 8
private const val CauseDepth = 8

private val NeverReachedCodes = setOf(
    NSURLErrorCannotFindHost,
    NSURLErrorCannotConnectToHost,
    NSURLErrorDNSLookupFailed,
    NSURLErrorNotConnectedToInternet,
    NSURLErrorSecureConnectionFailed,
    NSURLErrorServerCertificateHasBadDate,
    NSURLErrorServerCertificateUntrusted,
    NSURLErrorServerCertificateHasUnknownRoot,
    NSURLErrorServerCertificateNotYetValid,
)

actual fun Throwable.neverReachedServer(): Boolean = generateSequence(this) { it.cause }.take(CauseDepth).any { cause ->
    cause is DarwinHttpRequestException && cause.origin.code in NeverReachedCodes
}

actual fun Throwable.isTransportFailure(): Boolean =
    this is OkioIOException ||
        this is KotlinxIOException ||
        this is DarwinHttpRequestException ||
        this is HttpRequestTimeoutException ||
        neverReachedServer()

actual val PlatformNetworkLog: NetworkLog = NetworkLog { NSLog("Network: %@", it) }

actual fun Throwable.diagnosis(): String {
    val causes = generateSequence(cause) { it.cause }
        .take(CausesListed)
        .map { it::class.simpleName ?: "Throwable" }
        .toList()
    val text = message?.substringBefore('?')
    return "${this::class.simpleName ?: "Throwable"}: $text, causes $causes"
}
