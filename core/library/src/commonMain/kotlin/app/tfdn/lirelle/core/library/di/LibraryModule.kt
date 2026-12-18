package app.tfdn.lirelle.core.library.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.tfdn.lirelle.core.library.DataStoreLibraryPreferences
import app.tfdn.lirelle.core.library.LibraryPreferences
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import kotlin.time.Clock

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LibraryDataStore

/** What the library takes from the device, whoever is signed in: how its lists are shown, and the wall clock. */
@BindingContainer
@ContributesTo(AppScope::class)
object LibraryDeviceModule {

    @Provides
    @SingleIn(AppScope::class)
    fun libraryPreferences(@LibraryDataStore dataStore: DataStore<Preferences>): LibraryPreferences =
        DataStoreLibraryPreferences(dataStore)

    /** The time of day, for what is shown as "2 hours ago"; never for measuring how long something took. */
    @Provides
    fun wallClock(): Clock = Clock.System
}
