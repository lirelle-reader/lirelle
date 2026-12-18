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
import app.tfdn.lirelle.feature.settings.appearance.AppearanceStore
import app.tfdn.lirelle.feature.settings.appearance.DataStoreAppearanceStore
import app.tfdn.lirelle.feature.settings.appearance.NightMode
import app.tfdn.lirelle.feature.settings.appearance.SystemNightMode
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn

/** How the app looks on this device, whoever is signed in: a sign-out leaves it alone. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppearanceDataStore

@BindingContainer
@ContributesTo(AppScope::class)
object AppearanceModule {

    /** A file of the device, outside every profile's folder: a sign-out leaves it. */
    @Provides
    @SingleIn(AppScope::class)
    @AppearanceDataStore
    fun appearanceDataStore(context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile("appearance") }

    @Provides
    @SingleIn(AppScope::class)
    fun appearanceStore(@AppearanceDataStore dataStore: DataStore<Preferences>): AppearanceStore =
        DataStoreAppearanceStore(dataStore)

    @Provides
    fun nightMode(context: Context): NightMode =
        SystemNightMode(context.getSystemService(UiModeManager::class.java))
}
