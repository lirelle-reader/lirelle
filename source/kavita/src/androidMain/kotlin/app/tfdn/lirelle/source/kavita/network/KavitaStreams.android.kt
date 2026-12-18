package app.tfdn.lirelle.source.kavita.network

import app.tfdn.lirelle.core.comics.PageOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.IOException

internal actual fun PageOutputStream.writeBlock(bytes: ByteArray, offset: Int, length: Int) {
    write(bytes, offset, length)
}

internal actual fun PageOutputStream.flushOutput() {
    flush()
}

/**
 * [source] into [sink], a block at a time: used for blocking streams such as `ZipInputStream`. A read ended by the
 * fetch being given up is not a failure of the server; a write that fails is the device's ([SinkFailure]). The sink
 * is neither flushed nor closed.
 */
internal suspend fun copyBlocks(source: InputStream, sink: OutputStream) {
    val block = ByteArray(BlockBytes)
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = try {
            source.read(block)
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            throw failure
        }
        if (read < 0) break
        onDevice { sink.write(block, 0, read) }
    }
}
