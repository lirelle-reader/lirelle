@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.audio.di

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.tfdn.lirelle.core.audio.ListeningFiles
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

private const val DataStoreFolder = "datastore"
private const val DataStoreExtension = ".preferences_pb"

/** iOS DataStore path for device-wide player settings. */
@BindingContainer
@ContributesTo(AppScope::class)
object PlayerSettingsDevicePlatformModule {

    @Provides
    @SingleIn(AppScope::class)
    @PlayerSettingsDataStore
    fun playerSettingsDataStore(fileSystem: FileSystem): DataStore<Preferences> {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = NSApplicationSupportDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        val base = requireNotNull(url?.path) { "iOS Application Support directory unavailable" }.toPath()
        val dir = base / DataStoreFolder
        fileSystem.createDirectories(dir)
        return PreferenceDataStoreFactory.createWithPath(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { dir / "${ListeningFiles.PlayerSettings}$DataStoreExtension" }
    }
}
