package app.tfdn.lirelle.core.downloads.store

import okio.FileSystem
import okio.Path

internal actual fun usableSpaceBytes(fileSystem: FileSystem, root: Path): Long =
    generateSequence(root) { it.parent }.firstOrNull { fileSystem.exists(it) }?.toFile()?.usableSpace ?: 0L
