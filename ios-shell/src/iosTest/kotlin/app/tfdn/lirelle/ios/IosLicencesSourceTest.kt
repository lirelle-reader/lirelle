package app.tfdn.lirelle.ios

import app.tfdn.lirelle.ios.di.IosLicencesSource
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class IosLicencesSourceTest {

    @Test
    fun loadsBundledComponentsLibrariesAndGplLicenceText() = runTest {
        val licences = IosLicencesSource().load()
        assertTrue(licences.bundled.isNotEmpty(), "Expected bundled components (foliate-js, fonts) in iOS licences")
        assertTrue(licences.libraries.isNotEmpty(), "Expected Gradle libraries in iOS licences")
        val appLicenceText = licences.app.licences.singleOrNull()?.text
        assertNotNull(appLicenceText, "Expected GPL-3.0-or-later licence text for Lirelle")
        assertTrue(appLicenceText.contains("GNU GENERAL PUBLIC LICENSE"), "Unexpected app licence text")
    }
}
