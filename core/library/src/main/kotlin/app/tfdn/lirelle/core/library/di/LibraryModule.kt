package app.tfdn.lirelle.core.library.di

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.library.DataStoreLibraryPreferences
import app.tfdn.lirelle.core.library.LibraryFiles
import app.tfdn.lirelle.core.library.LibraryPreferences
import app.tfdn.lirelle.core.library.MonotonicClock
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

/** What the library takes from the device, whoever is signed in: how its lists are shown, and the clocks. */
@BindingContainer
@ContributesTo(AppScope::class)
object LibraryDeviceModule {

    /** The device's: how each list view is laid out, whoever is signed in. */
    @Provides
    @SingleIn(AppScope::class)
    @LibraryDataStore
    fun dataStore(context: Context): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile(LibraryFiles.Views) }

    @Provides
    @SingleIn(AppScope::class)
    fun libraryPreferences(@LibraryDataStore dataStore: DataStore<Preferences>): LibraryPreferences =
        DataStoreLibraryPreferences(dataStore)

    @Provides
    fun monotonicClock(): MonotonicClock = MonotonicClock { SystemClock.elapsedRealtime() }

    /** The time of day, for what is shown as "2 hours ago"; never for measuring how long something took. */
    @Provides
    fun wallClock(): Clock = Clock.System
}
