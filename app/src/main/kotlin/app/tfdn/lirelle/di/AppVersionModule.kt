package app.tfdn.lirelle.di

import app.tfdn.lirelle.BuildConfig
import app.tfdn.lirelle.core.network.di.AppVersion
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** The app's version name, as the build wrote it: the only place it enters the network layer (its user agent). */
@BindingContainer
@ContributesTo(AppScope::class)
object AppVersionModule {
    @Provides
    @AppVersion
    fun appVersion(): String = BuildConfig.VERSION_NAME
}
