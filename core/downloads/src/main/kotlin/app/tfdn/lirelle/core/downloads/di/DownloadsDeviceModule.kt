package app.tfdn.lirelle.core.downloads.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.downloads.store.DataStoreDownloadSettingsStore
import app.tfdn.lirelle.core.downloads.store.DownloadSettingsStore
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn

/** Which networks downloads may use: the device's, the same for every profile and kept when one is removed. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadSettingsDataStore

/** What the downloads keep for the device, whoever is signed in: their settings. */
@BindingContainer
@ContributesTo(AppScope::class)
object DownloadsDeviceModule {

    /** A file of its own, outside every profile's folders. */
    @Provides
    @SingleIn(AppScope::class)
    @DownloadSettingsDataStore
    fun downloadSettingsDataStore(context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile("download_settings") }

    @Provides
    @SingleIn(AppScope::class)
    fun downloadSettingsStore(@DownloadSettingsDataStore dataStore: DataStore<Preferences>): DownloadSettingsStore =
        DataStoreDownloadSettingsStore(dataStore)
}
