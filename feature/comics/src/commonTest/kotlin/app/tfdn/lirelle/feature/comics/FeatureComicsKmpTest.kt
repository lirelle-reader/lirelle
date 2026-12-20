package app.tfdn.lirelle.feature.comics

import androidx.compose.ui.graphics.Color
import app.tfdn.lirelle.core.comics.settings.Background
import app.tfdn.lirelle.feature.comics.page.colours
import app.tfdn.lirelle.feature.comics.resources.Res
import app.tfdn.lirelle.feature.comics.resources.comics_notes_button_count
import app.tfdn.lirelle.feature.comics.resources.comics_page
import app.tfdn.lirelle.feature.comics.resources.comics_settings_page_title
import app.tfdn.lirelle.feature.comics.strip.StripSlice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FeatureComicsKmpTest {

    @Test
    fun darkUnderSystemBarsFollowsBarOrPageLuminance() {
        val lightBar = Color.White
        val darkBar = Color.Black
        assertFalse(darkUnderSystemBars(barsOver = true, bar = lightBar, page = Background.Black.colours().background))
        assertTrue(darkUnderSystemBars(barsOver = true, bar = darkBar, page = Background.White.colours().background))
        assertTrue(darkUnderSystemBars(barsOver = false, bar = lightBar, page = Background.Black.colours().background))
        assertFalse(darkUnderSystemBars(barsOver = false, bar = darkBar, page = Background.White.colours().background))
    }

    @Test
    fun stripSliceKeepsBounds() {
        val slice = StripSlice(top = 100, bottom = 500)
        assertEquals(100, slice.top)
        assertEquals(500, slice.bottom)
    }

    @Test
    fun composeResourcesExposeComicsStringsAndPlurals() {
        assertNotNull(Res.string.comics_page)
        assertNotNull(Res.string.comics_settings_page_title)
        assertNotNull(Res.plurals.comics_notes_button_count)
    }
}
