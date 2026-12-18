package app.tfdn.lirelle.core.comics

import okio.FileSystem
import okio.IOException
import okio.Path

internal fun FileSystem.isRegularFile(path: Path): Boolean = metadataOrNull(path)?.isRegularFile == true

internal fun FileSystem.fileSize(path: Path): Long = metadataOrNull(path)?.size ?: 0L

internal fun FileSystem.deleteQuietly(path: Path) {
    try {
        delete(path, mustExist = false)
    } catch (_: IOException) {
        // Best-effort cleanup.
    }
}

internal fun FileSystem.deleteRecursivelyQuietly(path: Path) {
    try {
        deleteRecursively(path, mustExist = false)
    } catch (_: IOException) {
        // Best-effort cleanup.
    }
}
