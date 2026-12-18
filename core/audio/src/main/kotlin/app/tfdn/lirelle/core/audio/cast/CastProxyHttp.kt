package app.tfdn.lirelle.core.audio.cast

import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.FileSystem
import okio.Path
import okio.buffer
import java.io.BufferedInputStream
import java.io.OutputStream

private const val BufferSize = 16 * 1024
private const val MaxHeaderLines = 64
private const val MaxLineBytes = 8 * 1024
private const val MaxHeaderBytes = 32 * 1024
private const val HttpOk = 200
private const val HttpPartialContent = 206
private const val HttpRangeNotSatisfiable = 416
private const val HttpBadGateway = 502

internal data class RelayRequest(
    val client: OkHttpClient,
    val url: String,
    val fallbackContentType: String,
    val rangeHeader: String?,
    val headOnly: Boolean,
    /** Upstream calls in flight, cancelled when the proxy closes. */
    val activeCalls: PlatformConcurrentMap<Call, Unit>? = null,
)

private data class ByteRange(val start: Long, val end: Long)

internal fun FileSystem.serveLocalFile(
    output: OutputStream,
    file: Path,
    contentType: String,
    rangeHeader: String?,
    headOnly: Boolean,
) {
    val total = metadataOrNull(file)?.size ?: 0L
    val range = if (rangeHeader != null) {
        parseByteRange(rangeHeader, total)
    } else {
        ByteRange(0L, (total - 1L).coerceAtLeast(0L))
    }
    if (range == null) {
        val headers = listOf("Content-Range: bytes */$total", "Content-Length: 0")
        writeHttpHeaders(output, HttpRangeNotSatisfiable, "Range Not Satisfiable", headers)
        return
    }
    val length = if (total == 0L) 0L else (range.end - range.start + 1L)
    val isPartial = rangeHeader != null && total > 0L
    val headers = buildList {
        add("Content-Type: $contentType")
        add("Accept-Ranges: bytes")
        add("Content-Length: $length")
        if (isPartial) add("Content-Range: bytes ${range.start}-${range.end}/$total")
    }
    val status = if (isPartial) HttpPartialContent else HttpOk
    val reason = if (isPartial) "Partial Content" else "OK"
    writeHttpHeaders(output, status, reason, headers)
    if (!headOnly && length > 0L) copyFileSlice(file, range.start, length, output)
}

internal fun relayRemote(output: OutputStream, req: RelayRequest) {
    val request = Request.Builder().url(req.url).apply {
        if (req.headOnly) head() else get()
        if (req.rangeHeader != null) header("Range", req.rangeHeader)
    }.build()
    val call = req.client.newCall(request)
    req.activeCalls?.put(call, Unit)
    try {
        val response = runCatching { call.execute() }.getOrNull()
        if (response == null) {
            writeHttpStatus(output, HttpBadGateway, "Bad Gateway")
            return
        }
        response.use { res -> forwardResponse(output, res, req.fallbackContentType, req.headOnly) }
    } finally {
        req.activeCalls?.remove(call)
    }
}

/** Reads the header block after the request line; null when it exceeds [MaxHeaderBytes] or [MaxHeaderLines]. */
internal fun readHttpHeaders(input: BufferedInputStream): Map<String, String>? {
    val map = mutableMapOf<String, String>()
    var totalBytes = 0
    repeat(MaxHeaderLines) {
        val line = readHttpLine(input) ?: return null
        if (line.isEmpty()) return map
        totalBytes += line.length
        if (totalBytes > MaxHeaderBytes) return null
        val sep = line.indexOf(':')
        if (sep > 0) {
            map[line.substring(0, sep).trim().lowercase()] = line.substring(sep + 1).trim()
        }
    }
    return null
}

/** Reads one CRLF/LF-terminated line; null at end of stream or when the line exceeds [maxBytes]. */
internal fun readHttpLine(input: BufferedInputStream, maxBytes: Int = MaxLineBytes): String? {
    val sb = StringBuilder()
    while (true) {
        val b = input.read()
        if (b < 0) return if (sb.isEmpty()) null else sb.toString()
        if (b == '\n'.code) return sb.toString().trimEnd('\r')
        if (sb.length >= maxBytes) return null
        sb.append(b.toChar())
    }
}

internal fun writeHttpStatus(output: OutputStream, code: Int, reason: String) {
    writeHttpHeaders(output, code, reason, listOf("Content-Length: 0"))
}

internal fun writeHttpHeaders(output: OutputStream, code: Int, reason: String, headers: List<String>) {
    val text = buildString {
        append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        append("Access-Control-Allow-Origin: *\r\n")
        append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
        append("Access-Control-Allow-Headers: Range, Content-Type\r\n")
        append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
        append("Cache-Control: no-store\r\n")
        for (h in headers) append(h).append("\r\n")
        append("Connection: close\r\n\r\n")
    }
    output.write(text.encodeToByteArray())
    output.flush()
}

internal fun guessImageType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "png" -> "image/png"
    "webp" -> "image/webp"
    else -> "image/jpeg"
}

private fun FileSystem.copyFileSlice(file: Path, start: Long, length: Long, output: OutputStream) {
    openReadOnly(file).use { handle ->
        val source = handle.source(start).buffer()
        val buffer = ByteArray(BufferSize)
        var remaining = length
        while (remaining > 0L) {
            val read = source.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
        output.flush()
    }
}

private fun forwardResponse(
    output: OutputStream,
    res: Response,
    fallbackContentType: String,
    headOnly: Boolean,
) {
    val headers = buildList {
        add("Content-Type: ${res.header("Content-Type") ?: fallbackContentType}")
        add("Accept-Ranges: ${res.header("Accept-Ranges") ?: "bytes"}")
        res.header("Content-Length")?.let { add("Content-Length: $it") }
        res.header("Content-Range")?.let { add("Content-Range: $it") }
    }
    writeHttpHeaders(output, res.code, res.message.ifEmpty { "OK" }, headers)
    if (headOnly) return
    res.body.byteStream().use { upstream ->
        val buffer = ByteArray(BufferSize)
        while (true) {
            val read = upstream.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }
}

private fun parseByteRange(header: String, totalLength: Long): ByteRange? {
    if (totalLength <= 0L || !header.startsWith("bytes=")) return null
    val spec = header.removePrefix("bytes=").substringBefore(',').trim()
    val dash = spec.indexOf('-')
    if (dash < 0) return null
    val startPart = spec.substring(0, dash).trim()
    val endPart = spec.substring(dash + 1).trim()
    val bounds = if (startPart.isEmpty()) {
        val suffix = endPart.toLongOrNull()?.takeIf { it > 0L }
        suffix?.let { (totalLength - it).coerceAtLeast(0L) to (totalLength - 1L) }
    } else {
        val start = startPart.toLongOrNull()
        val end = if (endPart.isEmpty()) totalLength - 1L else endPart.toLongOrNull()?.coerceAtMost(totalLength - 1L)
        if (start != null && end != null) start to end else null
    }
    return bounds?.let { (s, e) -> if (s in 0L..e && e < totalLength) ByteRange(s, e) else null }
}
