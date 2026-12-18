package app.tfdn.lirelle.core.comics

import okio.BufferedSink
import okio.Closeable
import okio.FileSystem
import okio.Path
import okio.buffer

actual abstract class PageOutputStream : Closeable {
    abstract val sink: BufferedSink

    actual open override fun close() = Unit
}

internal actual fun openPageOutput(fileSystem: FileSystem, path: Path): PageOutputStream =
    BufferedSinkPageOutputStream(fileSystem.sink(path).buffer())

private class BufferedSinkPageOutputStream(override val sink: BufferedSink) : PageOutputStream() {
    override fun close() = sink.close()
}
