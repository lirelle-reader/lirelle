package app.tfdn.lirelle.core.comics

import okio.FileSystem
import okio.Path
import okio.buffer

actual typealias PageOutputStream = java.io.OutputStream

internal actual fun openPageOutput(fileSystem: FileSystem, path: Path): PageOutputStream =
    fileSystem.sink(path).buffer().outputStream()
