package app.tfdn.lirelle.core.session.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.session.DataStorePendingOidcStore
import app.tfdn.lirelle.core.session.DataStoreProfileRegistry
import app.tfdn.lirelle.core.session.KeystoreTokenCipher
import app.tfdn.lirelle.core.session.PendingOidcStore
import app.tfdn.lirelle.core.session.ProfileDataFormats
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.SessionAdoption
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.TokenCipher
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.FileProfileAvatars
import app.tfdn.lirelle.core.session.profile.OpenProfiles
import app.tfdn.lirelle.core.session.profile.ProfileAvatars
import app.tfdn.lirelle.core.session.profile.ProfileGraphs
import app.tfdn.lirelle.core.session.profile.ProfileRoots
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import kotlin.uuid.Uuid
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/** Long enough that two profiles of one device never draw the same; the registry draws again if they do. */
private const val ProfileIdLength = 8

private const val RegistryFile = "profiles"
private const val OldSessionFile = "session"
private const val AvatarsFolder = "avatars"

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SessionDataStore

/** The registry of profiles and what signing in needs: the device's, whoever is signed in. */
@BindingContainer
@ContributesTo(AppScope::class)
object SessionModule {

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

    /** One registry, seen as the session of the current profile and as the profiles themselves. */
    @Provides
    @SingleIn(AppScope::class)
    fun registry(@SessionDataStore dataStore: DataStore<Preferences>, cipher: TokenCipher): DataStoreProfileRegistry =
        DataStoreProfileRegistry(dataStore, cipher) { Uuid.random().toString().take(ProfileIdLength) }

    @Provides
    fun sessionStore(registry: DataStoreProfileRegistry): SessionStore = registry

    @Provides
    fun profileStore(registry: DataStoreProfileRegistry): ProfileStore = registry

    @Provides
    @SingleIn(AppScope::class)
    fun pendingOidcStore(@SessionDataStore dataStore: DataStore<Preferences>, cipher: TokenCipher): PendingOidcStore =
        DataStorePendingOidcStore(dataStore, cipher)

    @Provides
    @SingleIn(AppScope::class)
    fun profileRoots(context: Context, fileSystem: FileSystem): ProfileRoots =
        ProfileRoots(context.filesDir.toOkioPath(), context.cacheDir.toOkioPath(), fileSystem)

    /** The accounts' pictures: the device's, beside the registry, so that a sleeping profile's can be shown. */
    @Provides
    @SingleIn(AppScope::class)
    fun profileAvatars(context: Context, fileSystem: FileSystem): ProfileAvatars =
        FileProfileAvatars(context.filesDir.toOkioPath() / AvatarsFolder, fileSystem = fileSystem)

    @Provides
    fun openProfiles(graphs: ProfileGraphs): OpenProfiles = graphs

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

/**
 * The registry seen as what is told of the format of a profile's data by whoever opens the profile, and the
 * device's file system. Apart from [SessionModule], which has as many providers as one object should.
 */
@BindingContainer
@ContributesTo(AppScope::class)
object ProfileFormatsModule {

    @Provides
    fun profileDataFormats(registry: DataStoreProfileRegistry): ProfileDataFormats = registry

    @Provides
    @SingleIn(AppScope::class)
    fun fileSystem(): FileSystem = FileSystem.SYSTEM
}
