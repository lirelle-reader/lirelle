package app.tfdn.lirelle.core.downloads.engine

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response
import okio.IOException

private const val PartialContent = 206
private const val RangeNotSatisfiable = 416
private const val ProgressEveryMillis = 250L

/** `bytes <from>-<to>/<total>`, the total being `*` when the server does not know it. */
private val ContentRange = Regex("""bytes (\d+)-\d+/(\d+|\*)""")

// `bytes */<total>`, which servers such as Audiobookshelf send with 500 instead of 416 when asked past the end.
private val UnsatisfiableRange = Regex("""bytes \*/\d+""")

/**
 * Where the body of an answer starts in the file, and the file's whole length when the answer says it.
 */
internal data class BodyStart(val from: Long, val totalBytes: Long?)

internal fun rangedRequest(url: String, from: Long): Request {
    val request = Request.Builder().url(url)
    if (from > 0) request.header("Range", "bytes=$from-")
    return request.build()
}

/**
 * What the body of a successful answer to a request from [asked] is: the rest of the file from there
 * (206 with a matching `Content-Range`), or the whole file when the server ignored the range (200).
 * Null when it is a part of the file that starts elsewhere: nothing to append.
 */
internal fun Response.bodyStart(asked: Long): BodyStart? {
    if (code != PartialContent) return BodyStart(0, body.contentLength().takeIf { it >= 0 })
    val range = header("Content-Range")?.let { ContentRange.matchEntire(it.trim()) } ?: return null
    val (from, total) = range.destructured
    return BodyStart(asked, total.toLongOrNull()).takeIf { from.toLongOrNull() == asked }
}

/** The server has nothing from where the part ends: the part is not of the file it has now. */
internal val Response.refusesRange: Boolean
    get() = code == RangeNotSatisfiable || header("Content-Range")?.trim()?.matches(UnsatisfiableRange) == true

/**
 * Runs [block], which uses this call on a thread it blocks, and cancels the call as soon as the
 * coroutine is cancelled: a read waiting for the server then fails at once instead of waiting on.
 */
internal suspend fun <T> Call.cancelledWithCaller(block: suspend () -> T): T = coroutineScope {
    // The handler runs on the thread that cancels: no dispatcher has to be free for it.
    val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
        suspendCancellableCoroutine<Unit> { it.invokeOnCancellation { cancel() } }
    }
    try {
        block()
    } finally {
        watcher.cancel()
    }
}

/** A failure to write on the device, apart from those of the network that reads throw. */
internal class WriteFailed(cause: IOException) : IOException(cause)

private val NoSpaceMessages = listOf("ENOSPC", "No space left on device")

/** Whether this failure, or one that caused it, is the system saying the device is full. */
internal fun IOException.saysNoSpace(): Boolean = generateSequence<Throwable>(this) { it.cause }
    .any { failure -> NoSpaceMessages.any { failure.message?.contains(it) == true } }

/** Tells the bytes received, the first time and then no more often than every quarter of a second. */
internal class Progress(private val now: () -> Long, private val tell: (Long) -> Unit) {
    private var toldAt: Long? = null

    fun received(bytes: Long) {
        val time = now()
        val last = toldAt
        if (last != null && time - last < ProgressEveryMillis) return
        toldAt = time
        tell(bytes)
    }
}
