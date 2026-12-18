@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.session.di

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.tfdn.lirelle.core.session.KeychainTokenCipher
import app.tfdn.lirelle.core.session.TokenCipher
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.FileProfileAvatars
import app.tfdn.lirelle.core.session.profile.ProfileAvatars
import app.tfdn.lirelle.core.session.profile.ProfileRoots
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

private const val DataStoreFolder = "datastore"
private const val DataStoreExtension = ".preferences_pb"

/** iOS-specific storage roots and Keychain cipher bindings. */
@BindingContainer
@ContributesTo(AppScope::class)
object SessionPlatformModule {

    @Provides
    @SingleIn(AppScope::class)
    @SessionDataStore
    fun dataStore(fileSystem: FileSystem): DataStore<Preferences> {
        val dir = appSupportDir() / DataStoreFolder
        fileSystem.createDirectories(dir)
        return PreferenceDataStoreFactory.createWithPath(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { dir / "$RegistryFile$DataStoreExtension" }
    }

    @Provides
    @SingleIn(AppScope::class)
    fun tokenCipher(): TokenCipher = KeychainTokenCipher()

    @Provides
    @SingleIn(AppScope::class)
    fun profileRoots(fileSystem: FileSystem): ProfileRoots =
        ProfileRoots(appSupportDir(), cachesDir(), fileSystem)

    @Provides
    @SingleIn(AppScope::class)
    fun profileAvatars(fileSystem: FileSystem): ProfileAvatars =
        FileProfileAvatars(appSupportDir() / AvatarsFolder, fileSystem = fileSystem)

    private fun appSupportDir(): Path = directoryPath(NSApplicationSupportDirectory)

    private fun cachesDir(): Path = directoryPath(NSCachesDirectory)

    private fun directoryPath(directory: ULong): Path {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = directory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        return requireNotNull(url?.path) { "iOS system directory $directory unavailable" }.toPath()
    }
}
