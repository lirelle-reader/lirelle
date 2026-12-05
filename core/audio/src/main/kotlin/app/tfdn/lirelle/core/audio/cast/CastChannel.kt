package app.tfdn.lirelle.core.audio.cast

import android.annotation.SuppressLint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

private const val DefaultConnectTimeoutMs = 8_000

/** Bidirectional CastV2 message transport. */
interface CastChannel : Closeable {
    suspend fun connect()

    suspend fun send(message: CastMessage)

    /** Reads the next message, or returns `null` when the peer closed the connection. */
    suspend fun receive(): CastMessage?
}

/**
 * Direct TLS CastV2 transport to a local Chromecast receiver.
 *
 * Chromecast devices present self-signed device certificates on the LAN; the permissive [X509TrustManager]
 * is strictly scoped to this single [SSLSocket] and never alters global TLS configuration.
 */
class TlsCastChannel(
    private val host: String,
    private val port: Int,
    private val connectTimeoutMs: Int = DefaultConnectTimeoutMs,
) : CastChannel {
    private val writeMutex = Mutex()
    private var socket: SSLSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override suspend fun connect() = withContext(Dispatchers.IO) {
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(CastSelfSignedTrustManager), SecureRandom())
        }
        val target = InetSocketAddress(host, port)
        val tlsSocket = sslContext.socketFactory.createSocket() as SSLSocket
        try {
            tlsSocket.connect(target, connectTimeoutMs)
            // Bound each handshake read so a receiver that accepts TCP but stalls TLS cannot block forever,
            // then restore indefinite reads for the long-lived message loop.
            tlsSocket.soTimeout = connectTimeoutMs
            tlsSocket.startHandshake()
            tlsSocket.soTimeout = 0
        } catch (e: IOException) {
            runCatching { tlsSocket.close() }
            throw e
        }
        socket = tlsSocket
        input = tlsSocket.inputStream
        output = tlsSocket.outputStream
    }

    override suspend fun send(message: CastMessage) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                val out = output ?: throw IOException("CastChannel is not connected")
                CastMessageCodec.writeFrame(out, message)
            }
        }
    }

    override suspend fun receive(): CastMessage? = withContext(Dispatchers.IO) {
        val stream = input ?: return@withContext null
        CastMessageCodec.readFrame(stream)
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }
}

/**
 * CastV2 receivers on the local LAN present device-generated self-signed TLS certificates on port 8009.
 */
@SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
private object CastSelfSignedTrustManager : X509TrustManager {
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
}
