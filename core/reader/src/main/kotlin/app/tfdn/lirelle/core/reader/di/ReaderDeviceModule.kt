package app.tfdn.lirelle.core.reader.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.reader.settings.DataStoreReaderSettingsStore
import app.tfdn.lirelle.core.reader.settings.ReaderSettingsStore
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn

/** How books are shown: the device's, the same for every profile, kept when one is removed. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ReaderSettingsDataStore

/** What the reader keeps for the device, whoever reads on it. */
@BindingContainer
@ContributesTo(AppScope::class)
object ReaderDeviceModule {

    /** A file of the application, outside every profile's folder. */
    @Provides
    @SingleIn(AppScope::class)
    @ReaderSettingsDataStore
    fun settingsDataStore(context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile("reader_settings") }

    @Provides
    @SingleIn(AppScope::class)
    fun settingsStore(@ReaderSettingsDataStore dataStore: DataStore<Preferences>): ReaderSettingsStore =
        DataStoreReaderSettingsStore(dataStore)
}
