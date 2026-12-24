package app.tfdn.lirelle.core.watch

import java.io.InputStream
import java.io.OutputStream

internal data class ParsedHttpRequest(
    val method: String,
    val path: String,
    val rangeHeader: String?,
)

internal data class ParsedRelayRoute(
    val token: String,
    val trackIndex: Int,
    val isCover: Boolean,
)

private const val MaxHeaderLines = 64
private const val MaxLineBytes = 4096
private const val CoverPathSegments = 3
private const val TrackPathSegments = 4
private const val TrackIndexSegment = 3

internal fun parseHttpRequest(input: InputStream): ParsedHttpRequest? {
    val requestLine = readAsciiLine(input) ?: return null
    val parts = requestLine.split(' ')
    if (parts.size < 2) return null
    val method = parts[0].uppercase()
    val rawPath = parts[1].substringBefore('?')
    var range: String? = null
    var headerLines = 0
    var line = readAsciiLine(input)
    while (headerLines < MaxHeaderLines && !line.isNullOrEmpty()) {
        val colon = line.indexOf(':')
        if (colon > 0 && line.substring(0, colon).trim().equals("Range", ignoreCase = true)) {
            range = line.substring(colon + 1).trim()
        }
        headerLines++
        line = readAsciiLine(input)
    }
    return ParsedHttpRequest(method = method, path = rawPath, rangeHeader = range)
}

private fun readAsciiLine(input: InputStream): String? {
    val sb = StringBuilder()
    var next = input.read()
    while (next >= 0 && next != '\n'.code && sb.length < MaxLineBytes) {
        sb.append(next.toChar())
        next = input.read()
    }
    if (next < 0 && sb.isEmpty()) return null
    if (sb.isNotEmpty() && sb[sb.length - 1] == '\r') {
        sb.deleteCharAt(sb.length - 1)
    }
    return sb.toString()
}

internal fun parseRelayRoute(path: String): ParsedRelayRoute? {
    val segments = path.trimStart('/').split('/')
    val validPrefix = segments.size >= CoverPathSegments && segments[0] == "watch" && segments[1].isNotEmpty()
    if (!validPrefix) return null
    val token = segments[1]
    return when {
        segments.size == CoverPathSegments && segments[2] == "cover" ->
            ParsedRelayRoute(token = token, trackIndex = -1, isCover = true)
        segments.size == TrackPathSegments && segments[2] == "track" ->
            segments[TrackIndexSegment].toIntOrNull()
                ?.takeIf { it >= 0 }
                ?.let { ParsedRelayRoute(token = token, trackIndex = it, isCover = false) }
        else -> null
    }
}

internal fun parseByteRangeHeader(header: String?, totalSize: Long): LongRange? {
    if (header == null || !header.startsWith("bytes=") || totalSize <= 0L) return null
    val spec = header.removePrefix("bytes=").substringBefore(',').trim()
    val dash = spec.indexOf('-')
    if (dash < 0) return null
    val startPart = spec.substring(0, dash).trim()
    val endPart = spec.substring(dash + 1).trim()
    return if (startPart.isEmpty()) {
        parseSuffixRange(endPart, totalSize)
    } else {
        parseExplicitRange(startPart, endPart, totalSize)
    }
}

private fun parseSuffixRange(endPart: String, totalSize: Long): LongRange? {
    val suffix = endPart.toLongOrNull()?.takeIf { it > 0L } ?: return null
    val start = (totalSize - suffix).coerceAtLeast(0L)
    return start..(totalSize - 1)
}

private fun parseExplicitRange(startPart: String, endPart: String, totalSize: Long): LongRange? {
    val start = startPart.toLongOrNull()?.takeIf { it in 0L until totalSize } ?: return null
    val end = if (endPart.isEmpty()) {
        totalSize - 1
    } else {
        endPart.toLongOrNull()?.takeIf { it >= start }?.coerceAtMost(totalSize - 1) ?: return null
    }
    return start..end
}

internal fun writeHttpStatusOnly(output: OutputStream, statusCode: Int, reason: String) {
    writeHttpHeaders(output, statusCode, reason, mapOf("Content-Length" to "0"))
}

internal fun writeHttpHeaders(
    output: OutputStream,
    statusCode: Int,
    reason: String,
    headers: Map<String, String>,
) {
    val sb = StringBuilder()
    sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(reason).append("\r\n")
    for ((key, value) in headers) {
        sb.append(key).append(": ").append(value).append("\r\n")
    }
    sb.append("Connection: close\r\n\r\n")
    output.write(sb.toString().encodeToByteArray())
}
