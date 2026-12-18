package app.tfdn.lirelle.core.downloads.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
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

    @Provides
    @SingleIn(AppScope::class)
    fun downloadSettingsStore(@DownloadSettingsDataStore dataStore: DataStore<Preferences>): DownloadSettingsStore =
        DataStoreDownloadSettingsStore(dataStore)
}
