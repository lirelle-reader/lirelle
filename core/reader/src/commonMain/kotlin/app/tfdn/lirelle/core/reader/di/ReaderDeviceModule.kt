package app.tfdn.lirelle.core.reader.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.tfdn.lirelle.core.reader.settings.DataStoreReaderSettingsStore
import app.tfdn.lirelle.core.reader.settings.ReaderSettingsStore
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn

internal const val ReaderSettingsFile = "reader_settings"

/** How books are shown: the device's, the same for every profile, kept when one is removed. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ReaderSettingsDataStore

/** What the reader keeps for the device, whoever reads on it. */
@BindingContainer
@ContributesTo(AppScope::class)
object ReaderDeviceModule {

    @Provides
    @SingleIn(AppScope::class)
    fun settingsStore(@ReaderSettingsDataStore dataStore: DataStore<Preferences>): ReaderSettingsStore =
        DataStoreReaderSettingsStore(dataStore)
}
