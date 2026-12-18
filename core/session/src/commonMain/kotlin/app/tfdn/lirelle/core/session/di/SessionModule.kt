package app.tfdn.lirelle.core.session.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.tfdn.lirelle.core.session.DataStorePendingOidcStore
import app.tfdn.lirelle.core.session.DataStoreProfileRegistry
import app.tfdn.lirelle.core.session.PendingOidcStore
import app.tfdn.lirelle.core.session.PlatformFileSystem
import app.tfdn.lirelle.core.session.ProfileDataFormats
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.TokenCipher
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.OpenProfiles
import app.tfdn.lirelle.core.session.profile.ProfileGraphs
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import kotlin.uuid.Uuid
import okio.FileSystem

/** Long enough that two profiles of one device never draw the same; the registry draws again if they do. */
private const val ProfileIdLength = 8

internal const val RegistryFile = "profiles"
internal const val AvatarsFolder = "avatars"

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SessionDataStore

/** The registry of profiles and what signing in needs: the device's, whoever is signed in. */
@BindingContainer
@ContributesTo(AppScope::class)
object SessionModule {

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
    fun openProfiles(graphs: ProfileGraphs): OpenProfiles = graphs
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
    fun fileSystem(): FileSystem = PlatformFileSystem
}
