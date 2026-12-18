package app.tfdn.lirelle.core.comics.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.comics.ComicsFiles
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** Android DataStore path for device-wide comics settings. */
@BindingContainer
@ContributesTo(AppScope::class)
object ComicSettingsDevicePlatformModule {

    /** A file of the device, outside every profile's folder: closing or removing a profile leaves it. */
    @Provides
    @SingleIn(AppScope::class)
    @ComicSettingsDataStore
    fun comicSettingsDataStore(context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile(ComicsFiles.Settings) }
}
