package app.tfdn.lirelle.core.network

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSLog
import platform.Foundation.NSURLErrorCannotConnectToHost
import platform.Foundation.NSURLErrorCannotFindHost
import platform.Foundation.NSURLErrorDNSLookupFailed
import platform.Foundation.NSURLErrorNetworkConnectionLost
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
    NSURLErrorNetworkConnectionLost,
)

actual fun Throwable.neverReachedServer(): Boolean = generateSequence(this) { it.cause }.take(CauseDepth).any { cause ->
    cause is DarwinHttpRequestException && cause.origin.code in NeverReachedCodes
}

actual val PlatformNetworkLog: NetworkLog = NetworkLog { NSLog("Network: %@", it) }

actual fun Throwable.diagnosis(): String {
    val causes = generateSequence(cause) { it.cause }
        .take(CausesListed)
        .map { it::class.simpleName ?: "Throwable" }
        .toList()
    val text = message?.substringBefore('?')
    return "${this::class.simpleName ?: "Throwable"}: $text, causes $causes"
}
