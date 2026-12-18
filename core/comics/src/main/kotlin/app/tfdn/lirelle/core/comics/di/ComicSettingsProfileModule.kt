package app.tfdn.lirelle.core.comics.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.tfdn.lirelle.core.comics.ComicsFiles
import app.tfdn.lirelle.core.comics.settings.ComicDeviceSettings
import app.tfdn.lirelle.core.comics.settings.ComicSettingsStore
import app.tfdn.lirelle.core.comics.settings.DataStoreComicSettingsStore
import app.tfdn.lirelle.core.session.profile.ProfileFolders
import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope

/** The direction each series and album of one profile is read in. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ComicDirectionsDataStore

/** The profile's half, and the whole store made of both: what reads an album is given the one of its profile. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object ComicSettingsProfileModule {

    /** Lets go of its file when the profile closes: the folder can then be deleted, or the profile opened again. */
    @Provides
    @SingleIn(ProfileScope::class)
    @ComicDirectionsDataStore
    fun comicDirectionsDataStore(folders: ProfileFolders, @ProfileLife life: CoroutineScope): DataStore<Preferences> =
        folders.newDataStore(ComicsFiles.Directions, life)

    @Provides
    @SingleIn(ProfileScope::class)
    fun comicSettingsStore(
        device: ComicDeviceSettings,
        @ComicDirectionsDataStore directions: DataStore<Preferences>,
    ): ComicSettingsStore = DataStoreComicSettingsStore(device, directions)
}
