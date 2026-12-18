@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.downloads.store

import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber

internal actual fun usableSpaceBytes(fileSystem: FileSystem, root: Path): Long {
    val existing = generateSequence(root) { it.parent }.firstOrNull { fileSystem.exists(it) } ?: return 0L
    val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(existing.toString(), error = null)
    val free = attributes?.get(NSFileSystemFreeSize) as? NSNumber
    return free?.longLongValue ?: 0L
}
