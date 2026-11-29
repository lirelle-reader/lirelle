package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.library.model.DownloadProgress
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody

private const val BlockBytes = 64 * 1024

/** The device could not take the bytes (no room left, a cache cleared under the fetch): not the server's doing. */
private class SinkFailure(cause: IOException) : RuntimeException(cause)

/**
 * An item's primary ebook, whole (`GET api/items/:id/ebook`), into the reader cache's sink, a block at a time:
 * nothing is held whole in memory, and a cancelled fetch stops between two blocks. The sink is flushed, neither
 * closed nor cleaned up: after a failure it holds the start of the file, which is the caller's to remove.
 */
internal object AbsEbookDownload {

    /** The ebook of [itemId], asked through [api], the profile's client for long transfers. */
    suspend fun fetch(
        api: AbsEbookFileApi,
        itemId: String,
        sink: OutputStream,
        onProgress: (DownloadProgress) -> Unit,
    ) {
        // Closed whatever happens, a cancellation before the copy starts included.
        api.ebook(itemId).use { body -> withContext(Dispatchers.IO) { copy(body, sink, onProgress) } }
    }

    /** [onProgress] counts the bytes of the body as they come, against its length when the server says it. */
    private suspend fun copy(body: ResponseBody, sink: OutputStream, onProgress: (DownloadProgress) -> Unit) {
        val total = body.contentLength().takeIf { it >= 0 }
        val source = body.byteStream()
        val block = ByteArray(BlockBytes)
        var copied = 0L
        onProgress(DownloadProgress(copied, total))
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = source.read(block)
            if (read < 0) break
            onDevice { sink.write(block, 0, read) }
            copied += read
            onProgress(DownloadProgress(copied, total))
        }
        onDevice { sink.flush() }
    }

    /** A failure of [action] is the device's, told apart from the network's (an `IOException` too). */
    private inline fun onDevice(action: () -> Unit) = try {
        action()
    } catch (failure: IOException) {
        throw SinkFailure(failure)
    }
}
