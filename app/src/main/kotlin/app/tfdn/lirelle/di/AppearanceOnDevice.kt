package app.tfdn.lirelle.di

import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.settings.appearance.AppearanceStore
import dev.zacsweers.metro.ContributesTo

/**
 * How the app looks on this device, as the application's own graph holds it. It is no account's, so it is kept
 * apart from [AccountDataOnDevice]. Only the test of what a sign-out leaves alone reads it.
 */
@ContributesTo(AppScope::class)
interface AppearanceOnDevice {
    fun appearance(): AppearanceStore
}
