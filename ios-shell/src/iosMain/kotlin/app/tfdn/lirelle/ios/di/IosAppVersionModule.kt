package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.network.di.AppVersion
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.settings.about.Licences
import app.tfdn.lirelle.feature.settings.about.LicencesSource
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import platform.Foundation.NSBundle

private const val DefaultVersion = "0.1.0"

/** The iOS app's marketing version from Info.plist and licences source for About. */
@BindingContainer
@ContributesTo(AppScope::class)
object IosAppVersionModule {
    @Provides
    @AppVersion
    fun appVersion(): String =
        NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: DefaultVersion

    @Provides
    fun licencesSource(): LicencesSource = LicencesSource {
        Licences(bundled = emptyList(), libraries = emptyList())
    }
}
