package app.tfdn.lirelle.feature.settings.appearance.di

import android.app.UiModeManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.settings.appearance.NightMode
import app.tfdn.lirelle.feature.settings.appearance.SystemNightMode
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** Android-specific appearance DataStore and system night mode bindings. */
@BindingContainer
@ContributesTo(AppScope::class)
object AppearancePlatformModule {

    /** A file of the device, outside every profile's folder: a sign-out leaves it. */
    @Provides
    @SingleIn(AppScope::class)
    @AppearanceDataStore
    fun appearanceDataStore(context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile(AppearanceFile) }

    @Provides
    fun nightMode(context: Context): NightMode =
        SystemNightMode(context.getSystemService(UiModeManager::class.java))
}
