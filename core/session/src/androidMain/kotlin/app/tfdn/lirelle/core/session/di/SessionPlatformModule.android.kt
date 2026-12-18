package app.tfdn.lirelle.core.session.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.session.DataStoreProfileRegistry
import app.tfdn.lirelle.core.session.KeystoreTokenCipher
import app.tfdn.lirelle.core.session.SessionAdoption
import app.tfdn.lirelle.core.session.TokenCipher
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.FileProfileAvatars
import app.tfdn.lirelle.core.session.profile.ProfileAvatars
import app.tfdn.lirelle.core.session.profile.ProfileRoots
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okio.FileSystem
import okio.Path.Companion.toOkioPath

private const val OldSessionFile = "session"

/** Android-specific storage roots, Keystore cipher, and legacy single-session migration bindings. */
@BindingContainer
@ContributesTo(AppScope::class)
object SessionPlatformModule {

    @Provides
    @SingleIn(AppScope::class)
    @SessionDataStore
    fun dataStore(context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.createWithPath(
            // A file that cannot be parsed is replaced: the user signs in again instead of crashing at every start.
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile(RegistryFile).toOkioPath() }

    @Provides
    @SingleIn(AppScope::class)
    fun tokenCipher(): TokenCipher = KeystoreTokenCipher()

    @Provides
    @SingleIn(AppScope::class)
    fun profileRoots(context: Context, fileSystem: FileSystem): ProfileRoots =
        ProfileRoots(context.filesDir.toOkioPath(), context.cacheDir.toOkioPath(), fileSystem)

    /** The accounts' pictures: the device's, beside the registry, so that a sleeping profile's can be shown. */
    @Provides
    @SingleIn(AppScope::class)
    fun profileAvatars(context: Context, fileSystem: FileSystem): ProfileAvatars =
        FileProfileAvatars(context.filesDir.toOkioPath() / AvatarsFolder, fileSystem = fileSystem)

    /** For the migration of an installation from before the profiles, whose one session was in `session`. */
    @Provides
    fun sessionAdoption(
        context: Context,
        registry: DataStoreProfileRegistry,
        fileSystem: FileSystem,
    ): SessionAdoption = registry.adoption(
        sessionFile = context.preferencesDataStoreFile(OldSessionFile).toOkioPath(),
        registryFile = context.preferencesDataStoreFile(RegistryFile).toOkioPath(),
        fileSystem = fileSystem,
    )
}
