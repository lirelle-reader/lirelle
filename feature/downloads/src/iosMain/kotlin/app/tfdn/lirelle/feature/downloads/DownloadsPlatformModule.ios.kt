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

/** iOS-specific storage capacity binding for the Downloads screen. */
@BindingContainer
@ContributesTo(AppScope::class)
object DownloadsPlatformModule {

    @Provides
    fun deviceTotalStorage(): DeviceTotalStorage = DeviceTotalStorage {
        val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(NSHomeDirectory(), error = null)
        val total = attributes?.get(NSFileSystemSize) as? NSNumber
        total?.longLongValue ?: 0L
    }
}
