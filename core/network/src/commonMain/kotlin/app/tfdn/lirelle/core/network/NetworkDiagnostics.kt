package app.tfdn.lirelle.core.network

import kotlin.concurrent.Volatile

/**
 * Whether this failure says the request never left: the connection itself could not be made (no network, an
 * unknown host, a refused connection, no route, a failed TLS handshake, a connection timeout). A timeout or a
 * reset once connected, or a failure while reading the answer, may come after the server acted.
 */
expect fun Throwable.neverReachedServer(): Boolean

/**
 * Whether this failure is a network/transport I/O error (Okio `IOException`, Ktor/kotlinx-io `IOException`,
 * Darwin `NSURLSession` failure, or request timeout) that should map to [ApiError.ServerUnreachable].
 */
expect fun Throwable.isTransportFailure(): Boolean

/** Where failures of network calls are told, for diagnosis. */
fun interface NetworkLog {
    fun warn(message: String)

    companion object {
        /** Tells nothing: release builds, tests. */
        val None = NetworkLog {}
    }
}

/** Platform debug logger (Logcat on Android, NSLog on iOS). */
expect val PlatformNetworkLog: NetworkLog

/**
 * Where the network layer tells why a call could not reach the server: nowhere unless a debug build sets
 * [log] at start-up. What is told carries no host beyond what an exception says, no query, no header.
 */
object NetworkDiagnostics {
    @Volatile
    var log: NetworkLog = NetworkLog.None
}

/**
 * "SocketTimeoutException: timeout, causes [SocketException]", without any query an exception's message holds:
 * what a source tells [NetworkDiagnostics.log] of a call that could not reach its server.
 */
expect fun Throwable.diagnosis(): String
