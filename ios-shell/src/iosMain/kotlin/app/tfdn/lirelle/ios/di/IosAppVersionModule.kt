package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.network.di.AppVersion
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.feature.settings.about.Licences
import app.tfdn.lirelle.feature.settings.about.LicencesSource
import app.tfdn.lirelle.feature.settings.about.appComponent
import app.tfdn.lirelle.feature.settings.about.licencesOf
import app.tfdn.lirelle.ios.resources.Res
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSBundle

private const val DefaultVersion = "0.1.0"
private const val AboutLibrariesResource = "files/aboutlibraries.json"
private const val AppLicenceResource = "files/gpl_3_0_or_later.txt"

/**
 * Reads the build-time generated `aboutlibraries.json` and Lirelle's GPL-3.0-or-later licence text
 * from `:ios-shell` Compose resources, falling back cleanly to empty lists / null text on error.
 */
class IosLicencesSource : LicencesSource {
    override suspend fun load(): Licences = withContext(Dispatchers.IO) {
        val json = readTextOrNull(AboutLibrariesResource)
        val lists = if (json == null) Licences(bundled = emptyList(), libraries = emptyList()) else licencesOf(json)
        lists.copy(app = appComponent(licenceText = readTextOrNull(AppLicenceResource)))
    }

    private suspend fun readTextOrNull(path: String): String? = try {
        Res.readBytes(path).decodeToString()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/** The iOS app's marketing version from Info.plist and licences source for About. */
@BindingContainer
@ContributesTo(AppScope::class)
object IosAppVersionModule {
    @Provides
    @AppVersion
    fun appVersion(): String =
        NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: DefaultVersion

    @Provides
    fun licencesSource(): LicencesSource = IosLicencesSource()
}
