@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.feature.settings.appearance.di

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.settings.appearance.IosNightMode
import app.tfdn.lirelle.feature.settings.appearance.NightMode
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

private const val DataStoreFolder = "datastore"
private const val DataStoreExtension = ".preferences_pb"

/** iOS-specific appearance DataStore and interface style bindings. */
@BindingContainer
@ContributesTo(AppScope::class)
object AppearancePlatformModule {

    @Provides
    @SingleIn(AppScope::class)
    @AppearanceDataStore
    fun appearanceDataStore(fileSystem: FileSystem): DataStore<Preferences> {
        val dir = appSupportDir() / DataStoreFolder
        fileSystem.createDirectories(dir)
        return PreferenceDataStoreFactory.createWithPath(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { dir / "$AppearanceFile$DataStoreExtension" }
    }

    @Provides
    fun nightMode(): NightMode = IosNightMode()

    private fun appSupportDir(): Path {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = NSApplicationSupportDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        return requireNotNull(url?.path) { "iOS Application Support directory unavailable" }.toPath()
    }
}
