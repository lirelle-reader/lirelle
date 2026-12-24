package app.tfdn.lirelle.feature.settings

import app.tfdn.lirelle.feature.settings.about.AppLicenceId
import app.tfdn.lirelle.feature.settings.about.Component
import app.tfdn.lirelle.feature.settings.about.Licence
import app.tfdn.lirelle.feature.settings.about.Licences
import app.tfdn.lirelle.feature.settings.about.appComponent
import app.tfdn.lirelle.feature.settings.about.withBreakPlaces
import app.tfdn.lirelle.feature.settings.resources.Res
import app.tfdn.lirelle.feature.settings.resources.settings_appearance
import app.tfdn.lirelle.feature.settings.resources.settings_comics
import app.tfdn.lirelle.feature.settings.resources.settings_downloads
import app.tfdn.lirelle.feature.settings.resources.settings_player
import app.tfdn.lirelle.feature.settings.resources.settings_reading
import app.tfdn.lirelle.feature.settings.resources.settings_watch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FeatureSettingsKmpTest {

    @Test
    fun settingsPageTitleMapsToComposeResources() {
        assertEquals(Res.string.settings_appearance, SettingsPage.Appearance.title)
        assertEquals(Res.string.settings_reading, SettingsPage.Reading.title)
        assertEquals(Res.string.settings_comics, SettingsPage.Comics.title)
        assertEquals(Res.string.settings_player, SettingsPage.Player.title)
        assertEquals(Res.string.settings_downloads, SettingsPage.Downloads.title)
        assertEquals(Res.string.settings_watch, SettingsPage.Watch.title)
    }

    @Test
    fun licencesComponentFindsAppBundledAndLibraryEntries() {
        val bundled = Component("b1", "Foliate", "John Factotum", bundled = true, licences = emptyList())
        val lib = Component(
            id = "l1",
            name = "Okio",
            author = "Square",
            bundled = false,
            licences = listOf(Licence("Apache-2.0", "Apache", null)),
        )
        val licences = Licences(bundled = listOf(bundled), libraries = listOf(lib), app = appComponent("GPL text"))

        assertEquals(AppLicenceId, licences.component(AppLicenceId)?.id)
        assertEquals(bundled, licences.component("b1"))
        assertEquals(lib, licences.component("l1"))
        assertNull(licences.component("missing"))
    }

    @Test
    fun withBreakPlacesInsertsZeroWidthSpacesAfterSeparators() {
        assertEquals("androidx.\u200Bcore:\u200Bcore-\u200Bktx", "androidx.core:core-ktx".withBreakPlaces())
    }
}
