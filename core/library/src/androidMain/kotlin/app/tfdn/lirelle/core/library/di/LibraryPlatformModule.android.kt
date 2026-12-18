package app.tfdn.lirelle.core.library.di

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.library.LibraryFiles
import app.tfdn.lirelle.core.library.MonotonicClock
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** Android DataStore path and monotonic clock for `:core:library`. */
@BindingContainer
@ContributesTo(AppScope::class)
object LibraryPlatformModule {

    /** The device's: how each list view is laid out, whoever is signed in. */
    @Provides
    @SingleIn(AppScope::class)
    @LibraryDataStore
    fun dataStore(context: Context): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile(LibraryFiles.Views) }

    @Provides
    fun monotonicClock(): MonotonicClock = MonotonicClock { SystemClock.elapsedRealtime() }
}
