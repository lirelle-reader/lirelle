@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.feature.downloads

import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemSize
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLVolumeTotalCapacityKey

/** iOS-specific storage capacity binding for the Downloads screen. */
@BindingContainer
@ContributesTo(AppScope::class)
object DownloadsPlatformModule {

    @Provides
    fun deviceTotalStorage(): DeviceTotalStorage = DeviceTotalStorage {
        val home = NSHomeDirectory()
        val values = NSURL.fileURLWithPath(home)
            .resourceValuesForKeys(listOf(NSURLVolumeTotalCapacityKey), error = null)
        val total = values?.get(NSURLVolumeTotalCapacityKey) as? NSNumber
            ?: NSFileManager.defaultManager
                .attributesOfFileSystemForPath(home, error = null)
                ?.get(NSFileSystemSize) as? NSNumber
        total?.longLongValue?.coerceAtLeast(0L) ?: 0L
    }
}
