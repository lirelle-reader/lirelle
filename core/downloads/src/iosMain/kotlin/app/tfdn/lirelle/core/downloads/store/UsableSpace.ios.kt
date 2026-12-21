@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.downloads.store

import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLVolumeAvailableCapacityForImportantUsageKey

/**
 * Available space for user-initiated downloads on iOS.
 *
 * Uses [NSURLVolumeAvailableCapacityForImportantUsageKey] so APFS purgeable space (which iOS reclaims
 * automatically when an app writes data) is included, matching iOS Settings. Falls back to
 * [NSFileSystemFreeSize] if the resource value is unavailable.
 */
internal actual fun usableSpaceBytes(fileSystem: FileSystem, root: Path): Long {
    val existing = generateSequence(root) { it.parent }.firstOrNull { fileSystem.exists(it) } ?: return 0L
    val path = existing.toString()
    val values = NSURL.fileURLWithPath(path)
        .resourceValuesForKeys(listOf(NSURLVolumeAvailableCapacityForImportantUsageKey), error = null)
    val important = values?.get(NSURLVolumeAvailableCapacityForImportantUsageKey) as? NSNumber
    if (important != null) return important.longLongValue.coerceAtLeast(0L)
    val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(path, error = null)
    val free = attributes?.get(NSFileSystemFreeSize) as? NSNumber
    return free?.longLongValue?.coerceAtLeast(0L) ?: 0L
}
