package app.tfdn.lirelle.core.watch

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.OutputStream
import java.net.Inet4Address
import kotlinx.coroutines.runBlocking
import okio.Buffer
import okio.BufferedSource
import okio.FileSystem
import okio.Source
import okio.buffer

private const val StreamBufferBytes = 32 * 1024
private const val HttpOk = 200
private const val HttpPartialContent = 206
private const val HttpRangeNotSatisfiable = 416

internal fun serveRelayAsset(
    fileSystem: FileSystem,
    asset: WatchRelayAsset,
    headOnly: Boolean,
    rangeHeader: String?,
    output: OutputStream,
) {
    val total = asset.sizeBytes
    val range = parseByteRangeHeader(rangeHeader, total)
    if (rangeHeader != null && range == null) {
        writeHttpHeaders(
            output = output,
            statusCode = HttpRangeNotSatisfiable,
            reason = "Range Not Satisfiable",
            headers = mapOf("Content-Range" to "bytes */$total", "Content-Length" to "0"),
        )
        return
    }
    val start = range?.first ?: 0L
    val end = range?.last ?: (total - 1).coerceAtLeast(0L)
    val contentLength = if (total == 0L) 0L else (end - start + 1)
    val headers = linkedMapOf(
        "Content-Type" to asset.mimeType,
        "Accept-Ranges" to "bytes",
        "Content-Length" to contentLength.toString(),
        "Cache-Control" to "private, no-store",
    )
    if (range != null) headers["Content-Range"] = "bytes $start-$end/$total"
    writeHttpHeaders(
        output = output,
        statusCode = if (range != null) HttpPartialContent else HttpOk,
        reason = if (range != null) "Partial Content" else "OK",
        headers = headers,
    )
    if (!headOnly && contentLength > 0) {
        streamRelayAssetRange(fileSystem, asset, start, end, output)
    }
}

private fun streamRelayAssetRange(
    fileSystem: FileSystem,
    asset: WatchRelayAsset,
    start: Long,
    endInclusive: Long,
    output: OutputStream,
) {
    val totalBytes = endInclusive - start + 1
    when (asset) {
        is WatchRelayAsset.LocalFile -> fileSystem.openReadOnly(asset.path).use { handle ->
            handle.source(start).buffer().use { copyBoundedToStream(it, totalBytes, output) }
        }
        is WatchRelayAsset.RemoteStream -> {
            val raw = runBlocking { asset.openRange(start, endInclusive) }
            raw.buffer().use { copyBoundedToStream(it, totalBytes, output) }
        }
    }
}

internal suspend fun readRelayAssetBytes(
    fileSystem: FileSystem,
    asset: WatchRelayAsset,
    start: Long,
    endInclusive: Long,
): ByteArray {
    val count = endInclusive - start + 1
    return when (asset) {
        is WatchRelayAsset.LocalFile -> fileSystem.openReadOnly(asset.path).use { handle ->
            handle.source(start).use { drainSourceBytes(it, count) }
        }
        is WatchRelayAsset.RemoteStream -> asset.openRange(start, endInclusive).use { drainSourceBytes(it, count) }
    }
}

private fun copyBoundedToStream(source: BufferedSource, totalBytes: Long, output: OutputStream) {
    var remaining = totalBytes
    val buf = ByteArray(StreamBufferBytes)
    while (remaining > 0L) {
        val read = source.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
        if (read <= 0) break
        output.write(buf, 0, read)
        remaining -= read
    }
}

private fun drainSourceBytes(source: Source, totalBytes: Long): ByteArray {
    val buffer = Buffer()
    var remaining = totalBytes
    while (remaining > 0L) {
        val read = source.read(buffer, remaining)
        if (read < 0L) break
        remaining -= read
    }
    return buffer.readByteArray()
}

/** Resolves the device's current Wi-Fi IPv4 address, or `null` if not on Wi-Fi. */
fun resolveWifiIpv4Address(context: Context): String? {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val active = connectivity?.activeNetwork
    val caps = active?.let { connectivity.getNetworkCapabilities(it) }
    val links = active?.takeIf { caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        ?.let { connectivity.getLinkProperties(it) }
    return links?.linkAddresses
        ?.map { it.address }
        ?.filterIsInstance<Inet4Address>()
        ?.firstOrNull { !it.isLoopbackAddress }
        ?.hostAddress
}
