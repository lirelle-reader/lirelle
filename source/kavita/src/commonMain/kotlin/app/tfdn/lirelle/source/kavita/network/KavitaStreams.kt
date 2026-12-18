package app.tfdn.lirelle.source.kavita.network

import app.tfdn.lirelle.core.comics.PageOutputStream
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.BufferedSink
import okio.IOException

// The bytes Kavita sends (a page, a whole file), copied to the device a block at a time.

internal const val BlockBytes = 64 * 1024

/** The device could not take the bytes (no room left, a cache cleared under the fetch): not the server's doing. */
internal class SinkFailure(cause: IOException) : RuntimeException(cause)

/** A failure of [action] is the device's, and is told apart from the network's. */
internal inline fun <T> onDevice(action: () -> T): T = try {
    action()
} catch (failure: IOException) {
    throw SinkFailure(failure)
}

/**
 * [source] into [sink], a block at a time: nothing is held whole in memory, and a cancelled fetch stops between two
 * blocks. A read ended by the fetch being given up is not a failure of the server; a write that fails is the
 * device's ([SinkFailure]). The sink is neither flushed nor closed.
 */
internal suspend fun copyBlocks(
    source: ByteReadChannel,
    sink: BufferedSink,
    onChunk: (Long) -> Unit = {},
) {
    val block = ByteArray(BlockBytes)
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = try {
            source.readAvailable(block)
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            throw failure
        }
        if (read < 0) break
        onDevice { sink.write(block, 0, read) }
        if (read > 0) onChunk(read.toLong())
    }
}

/**
 * [source] into [sink], a block at a time: nothing is held whole in memory, and a cancelled fetch stops between two
 * blocks. A read ended by the fetch being given up is not a failure of the server; a write that fails is the
 * device's ([SinkFailure]). The sink is neither flushed nor closed.
 */
internal suspend fun copyBlocks(
    source: ByteReadChannel,
    sink: PageOutputStream,
    onChunk: (Long) -> Unit = {},
) {
    val block = ByteArray(BlockBytes)
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = try {
            source.readAvailable(block)
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            throw failure
        }
        if (read < 0) break
        onDevice { sink.writeBlock(block, 0, read) }
        if (read > 0) onChunk(read.toLong())
    }
}

internal expect fun PageOutputStream.writeBlock(bytes: ByteArray, offset: Int, length: Int)

internal expect fun PageOutputStream.flushOutput()
