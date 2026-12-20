package app.tfdn.lirelle.feature.settings.appearance.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.settings.appearance.AppearanceStore
import app.tfdn.lirelle.feature.settings.appearance.DataStoreAppearanceStore
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn

internal const val AppearanceFile = "appearance"

/** How the app looks on this device, whoever is signed in: a sign-out leaves it alone. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppearanceDataStore

@BindingContainer
@ContributesTo(AppScope::class)
object AppearanceModule {

    @Provides
    @SingleIn(AppScope::class)
    fun appearanceStore(@AppearanceDataStore dataStore: DataStore<Preferences>): AppearanceStore =
        DataStoreAppearanceStore(dataStore)
}
