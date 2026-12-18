package app.tfdn.lirelle.core.audio.cast

import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import app.tfdn.lirelle.core.ids.platform.secureRandomBytes
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okio.FileSystem
import okio.Path.Companion.toPath
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

private const val TokenBytes = 16
private const val HttpNoContent = 204
private const val HttpForbidden = 403
private const val HttpNotFound = 404
private const val HttpMethodNotAllowed = 405

/** One audio asset served by [CastMediaProxy]. */
data class ProxyAsset(
    val remoteUrl: String,
    val contentType: String,
)

/**
 * Ephemeral local HTTP/1.1 media proxy for Chromecast playback.
 *
 * Serves downloaded offline files directly from disk (`RandomAccessFile`) and relays remote assets/covers
 * through the active profile's authenticated [OkHttpClient] with HTTP `Range` support, gated by a fresh
 * 128-bit random URL path token per session.
 */
@OptIn(ExperimentalAtomicApi::class)
class CastMediaProxy(
    private val bindAddress: InetAddress,
    private val audioClient: OkHttpClient,
    private val coverClient: OkHttpClient,
    private val downloaded: DownloadedFiles,
    private val scope: CoroutineScope,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : Closeable {
    private val token: String = randomHexToken()
    private val serverSocket: ServerSocket = ServerSocket(0, 0, bindAddress)
    private var acceptJob: Job? = null

    @Volatile private var assets: List<ProxyAsset> = emptyList()
    @Volatile private var coverUrl: String? = null
    @Volatile private var closed: Boolean = false
    private val catalogVersion = AtomicInt(0)
    private val activeSockets = PlatformConcurrentMap<Socket, Unit>()
    private val activeCalls = PlatformConcurrentMap<Call, Unit>()

    val port: Int get() = serverSocket.localPort
    val baseUrl: String get() = "http://${bindAddress.hostAddress}:$port/cast/$token"

    fun start() {
        if (acceptJob != null || closed) return
        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !closed) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                activeSockets[client] = Unit
                launch(Dispatchers.IO) {
                    runCatching { client.use { handleClient(it) } }
                    activeSockets.remove(client)
                }
            }
        }
    }

    /** Updates the currently exposed audiobook assets and optional cover URL. */
    fun setCatalog(assets: List<ProxyAsset>, coverUrl: String?) {
        this.assets = assets
        this.coverUrl = coverUrl
        catalogVersion.incrementAndFetch()
    }

    fun assetUrl(index: Int): String = "$baseUrl/asset/$index?v=${catalogVersion.load()}"

    fun coverProxyUrl(): String? = coverUrl?.let { "$baseUrl/cover?v=${catalogVersion.load()}" }

    override fun close() {
        if (closed) return
        closed = true
        acceptJob?.cancel()
        runCatching { serverSocket.close() }
        // Release handlers blocked on a client read or an upstream transfer.
        activeCalls.keys.toList().forEach { runCatching { it.cancel() } }
        activeSockets.keys.toList().forEach { runCatching { it.close() } }
    }

    private fun handleClient(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val output = socket.getOutputStream()
        val requestLine = readHttpLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val target = parts[1]
        val path = target.substringBefore('?')
        val headers = readHttpHeaders(input) ?: return

        val prefix = "/cast/$token/"
        when {
            method == "OPTIONS" -> writeHttpStatus(output, HttpNoContent, "No Content")
            method != "GET" && method != "HEAD" -> writeHttpStatus(output, HttpMethodNotAllowed, "Method Not Allowed")
            !path.startsWith(prefix) -> writeHttpStatus(output, HttpForbidden, "Forbidden")
            // A URL from a previous catalog (another book) must not serve the current book's files.
            queryParam(target, "v") != catalogVersion.load().toString() ->
                writeHttpStatus(output, HttpNotFound, "Not Found")
            else -> routeRequest(output, path.removePrefix(prefix), headers["range"], headOnly = method == "HEAD")
        }
    }

    private fun routeRequest(output: OutputStream, route: String, rangeHeader: String?, headOnly: Boolean) {
        when {
            route == "cover" -> serveCover(output, headOnly)
            route.startsWith("asset/") -> {
                val asset = route.removePrefix("asset/").toIntOrNull()?.let { assets.getOrNull(it) }
                if (asset == null) {
                    writeHttpStatus(output, HttpNotFound, "Not Found")
                } else {
                    serveAsset(output, asset, rangeHeader, headOnly)
                }
            }
            else -> writeHttpStatus(output, HttpNotFound, "Not Found")
        }
    }

    private fun serveAsset(output: OutputStream, asset: ProxyAsset, rangeHeader: String?, headOnly: Boolean) {
        val localFile = downloaded.audio(asset.remoteUrl)
        if (localFile != null && fileSystem.metadataOrNull(localFile)?.isRegularFile == true) {
            fileSystem.serveLocalFile(output, localFile, asset.contentType, rangeHeader, headOnly)
        } else {
            val req = RelayRequest(audioClient, asset.remoteUrl, asset.contentType, rangeHeader, headOnly, activeCalls)
            relayRemote(output, req)
        }
    }

    private fun serveCover(output: OutputStream, headOnly: Boolean) {
        val url = coverUrl
        if (url == null) {
            writeHttpStatus(output, HttpNotFound, "Not Found")
            return
        }
        val local = if (url.startsWith("file:")) runCatching { URI(url).path?.toPath() }.getOrNull() else null
        if (local != null && fileSystem.metadataOrNull(local)?.isRegularFile == true) {
            fileSystem.serveLocalFile(output, local, guessImageType(local.name), rangeHeader = null, headOnly)
        } else {
            val req = RelayRequest(coverClient, url, "image/jpeg", rangeHeader = null, headOnly, activeCalls)
            relayRemote(output, req)
        }
    }
}

private fun queryParam(target: String, name: String): String? =
    target.substringAfter('?', "").split('&')
        .firstOrNull { it.substringBefore('=') == name }
        ?.substringAfter('=', "")

private fun randomHexToken(): String = secureRandomBytes(TokenBytes).toHexString()
