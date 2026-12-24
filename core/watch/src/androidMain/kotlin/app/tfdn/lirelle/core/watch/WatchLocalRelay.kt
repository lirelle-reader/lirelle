package app.tfdn.lirelle.core.watch

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import okio.FileSystem
import okio.IOException

/**
 * Ephemeral local HTTP/1.1 media relay + RFCOMM chunk provider for phone-to-watch transfers.
 *
 * Starts its `ServerSocket(0)` lazily on the first registered transfer and shuts it down automatically once
 * the last transfer is unregistered. Every transfer receives a fresh 128-bit random URL token
 * (`/watch/<token>/track/<index>` and `/watch/<token>/cover`), verified in constant time.
 */
class WatchLocalRelay(
    private val hostProvider: () -> String?,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val bindAddress: InetAddress? = null,
) : WatchRelayHost {

    private data class RegisteredTransfer(
        val token: String,
        val bundle: WatchRelayBundle,
    )

    private val lock = Any()
    private val random = SecureRandom()
    private val transfersById = ConcurrentHashMap<String, RegisteredTransfer>()
    private val transfersByToken = ConcurrentHashMap<String, RegisteredTransfer>()
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var workerPool: ExecutorService? = null

    override fun register(transferId: String, bundle: WatchRelayBundle): WatchRelayEndpoint = synchronized(lock) {
        val bytes = ByteArray(TokenBytes).also(random::nextBytes)
        val token = bytes.joinToString(separator = "") { b -> "%02x".format(b) }
        val entry = RegisteredTransfer(token = token, bundle = bundle)
        transfersById.put(transferId, entry)?.let { previous ->
            transfersByToken.remove(previous.token)
        }
        transfersByToken[token] = entry

        val host = hostProvider()
        val port = if (host != null) ensureServerStartedLocked() else null
        WatchRelayEndpoint(
            host = if (port != null) host else null,
            port = port,
            sessionToken = token,
        )
    }

    override fun unregister(transferId: String) = synchronized(lock) {
        val removed = transfersById.remove(transferId)
        if (removed != null) {
            transfersByToken.remove(removed.token)
        }
        if (transfersById.isEmpty()) {
            stopServerLocked()
        }
    }

    override suspend fun readChunk(
        transferId: String,
        fileIndex: Int,
        isCover: Boolean,
        offsetBytes: Long,
        maxBytes: Int,
    ): RelayChunkResult? {
        val bundle = transfersById[transferId]?.bundle
        val asset = bundle?.let { if (isCover) it.cover else it.tracks.getOrNull(fileIndex) }
        val valid = asset != null && offsetBytes >= 0 && maxBytes > 0
        if (!valid) return null
        if (offsetBytes >= asset.sizeBytes) {
            return RelayChunkResult(bytes = ByteArray(0), eof = true)
        }
        val length = minOf(maxBytes.toLong(), asset.sizeBytes - offsetBytes)
        val bytes = readRelayAssetBytes(fileSystem, asset, offsetBytes, offsetBytes + length - 1)
        return RelayChunkResult(bytes = bytes, eof = offsetBytes + bytes.size >= asset.sizeBytes)
    }

    override fun shutdown() = synchronized(lock) {
        transfersById.clear()
        transfersByToken.clear()
        stopServerLocked()
    }

    private fun ensureServerStartedLocked(): Int? {
        serverSocket?.takeIf { !it.isClosed }?.localPort?.let { return it }
        val socket = try {
            if (bindAddress != null) ServerSocket(0, Backlog, bindAddress) else ServerSocket(0, Backlog)
        } catch (_: IOException) {
            return null
        }
        val pool = ThreadPoolExecutor(
            0,
            MaxWorkerThreads,
            WorkerKeepAliveSeconds,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(MaxQueuedConnections),
        )
        serverSocket = socket
        workerPool = pool
        Thread({ acceptLoop(socket, pool) }, "LirelleWatchRelay").apply {
            isDaemon = true
            start()
        }
        return socket.localPort
    }

    private fun stopServerLocked() {
        val socket = serverSocket
        serverSocket = null
        try {
            socket?.close()
        } catch (_: IOException) {
            // Best effort shutdown.
        }
        for (client in activeSockets.toList()) {
            try {
                client.close()
            } catch (_: IOException) {
                // Best effort shutdown.
            }
        }
        activeSockets.clear()
        workerPool?.shutdownNow()
        workerPool = null
    }

    private fun acceptLoop(socket: ServerSocket, pool: ExecutorService) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                null
            } ?: break
            try {
                activeSockets.add(client)
                pool.execute { handleClient(client) }
            } catch (_: RuntimeException) {
                activeSockets.remove(client)
                try {
                    client.close()
                } catch (_: IOException) {
                    // Best effort close.
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.use { socket ->
                socket.soTimeout = SocketTimeoutMs
                val input = BufferedInputStream(socket.getInputStream())
                val output = BufferedOutputStream(socket.getOutputStream())
                try {
                    val request = parseHttpRequest(input) ?: return
                    serveRequest(request, output)
                    output.flush()
                } catch (_: IOException) {
                    // Client disconnected mid-transfer.
                }
            }
        } finally {
            activeSockets.remove(client)
        }
    }

    private fun serveRequest(request: ParsedHttpRequest, output: OutputStream) {
        val route = parseRelayRoute(request.path)
        val transfer = route?.let { candidate ->
            val candidateBytes = candidate.token.encodeToByteArray()
            transfersByToken.entries.firstOrNull { (token, _) ->
                MessageDigest.isEqual(token.encodeToByteArray(), candidateBytes)
            }?.value
        }
        val asset = if (route != null && transfer != null) {
            if (route.isCover) transfer.bundle.cover else transfer.bundle.tracks.getOrNull(route.trackIndex)
        } else {
            null
        }
        when {
            request.method != "GET" && request.method != "HEAD" ->
                writeHttpStatusOnly(output, HttpMethodNotAllowed, "Method Not Allowed")
            route == null -> writeHttpStatusOnly(output, HttpNotFound, "Not Found")
            transfer == null -> writeHttpStatusOnly(output, HttpForbidden, "Forbidden")
            asset == null -> writeHttpStatusOnly(output, HttpNotFound, "Not Found")
            else -> serveRelayAsset(fileSystem, asset, request.method == "HEAD", request.rangeHeader, output)
        }
    }

    companion object {
        private const val Backlog = 8
        private const val SocketTimeoutMs = 30_000
        private const val TokenBytes = 16
        private const val MaxWorkerThreads = 4
        private const val MaxQueuedConnections = 16
        private const val WorkerKeepAliveSeconds = 30L

        private const val HttpForbidden = 403
        private const val HttpNotFound = 404
        private const val HttpMethodNotAllowed = 405
    }
}
