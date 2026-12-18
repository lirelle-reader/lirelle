package app.tfdn.lirelle.core.comics

import app.tfdn.lirelle.core.comics.fetch.ImageSize
import app.tfdn.lirelle.core.comics.layout.Spread
import app.tfdn.lirelle.core.comics.layout.showsTwoPages
import app.tfdn.lirelle.core.comics.layout.spreadIndexOf
import app.tfdn.lirelle.core.comics.layout.spreads
import app.tfdn.lirelle.core.comics.panels.PagePixels
import app.tfdn.lirelle.core.comics.panels.Zone
import app.tfdn.lirelle.core.comics.panels.ZoneKind
import app.tfdn.lirelle.core.comics.panels.ZoneStore
import app.tfdn.lirelle.core.comics.panels.cutPage
import app.tfdn.lirelle.core.comics.pdf.DrawPlan
import app.tfdn.lirelle.core.comics.pdf.Drawing
import app.tfdn.lirelle.core.comics.pdf.FirstLongSidePx
import app.tfdn.lirelle.core.comics.pdf.MaxLongSidePx
import app.tfdn.lirelle.core.comics.pdf.boundedLongSide
import app.tfdn.lirelle.core.comics.pdf.needsDrawing
import app.tfdn.lirelle.core.comics.pdf.pixelSize
import app.tfdn.lirelle.core.comics.settings.Background
import app.tfdn.lirelle.core.comics.settings.ComicSettings
import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.core.comics.settings.Fit
import app.tfdn.lirelle.core.comics.settings.TwoPages
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.PagedKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class ComicsKmpTest {

    @Test
    fun comicSettingsDefaults() {
        val defaults = ComicSettings()
        assertEquals(Fit.Page, defaults.fit)
        assertEquals(TwoPages.Automatic, defaults.twoPages)
        assertEquals(Direction.LeftToRight, defaults.direction)
        assertEquals(Background.Black, defaults.background)
        assertFalse(defaults.panels)
        assertTrue(defaults.wholePageFirst)
    }

    @Test
    fun spreadLayoutRules() {
        assertTrue(showsTwoPages(TwoPages.Automatic, widthDp = 1280, heightDp = 800))
        assertFalse(showsTwoPages(TwoPages.Automatic, widthDp = 844, heightDp = 390))
        assertTrue(showsTwoPages(TwoPages.Always, widthDp = 844, heightDp = 390))
        assertFalse(showsTwoPages(TwoPages.Never, widthDp = 1280, heightDp = 800))

        val paired = spreads(pageCount = 6, wide = setOf(3), twoPages = true)
        assertEquals(
            listOf(Spread(0), Spread(1, 2), Spread(3), Spread(4, 5)),
            paired,
        )
        assertEquals(1, spreadIndexOf(paired, 2))
        assertEquals(2, spreadIndexOf(paired, 3))
        assertEquals(3, spreadIndexOf(paired, 99))
    }

    @Test
    fun panelCutFindsTwoPanelsAndRespectsDirection() {
        val page = twoSideBySidePanels(width = 400, height = 600)
        val ltr = cutPage(page, Direction.LeftToRight)
        val rtl = cutPage(page, Direction.RightToLeft)

        assertEquals(2, ltr.size)
        assertEquals(2, rtl.size)
        assertTrue(ltr[0].left < ltr[1].left)
        assertTrue(rtl[0].left > rtl[1].left)
    }

    @Test
    fun zoneStoreRoundTripOnFakeFileSystem() {
        val fs = FakeFileSystem()
        val store = ZoneStore(directory = "/zones".toPath(), now = { 1_000L }, fileSystem = fs)
        val key = ComicKey(fileId = FileId("album-1"), kind = PagedKind.Comic, contentVersion = "v1")
        val zones = listOf(
            Zone(0.05f, 0.05f, 0.45f, 0.95f, ZoneKind.Filled),
            Zone(0.55f, 0.05f, 0.95f, 0.95f, ZoneKind.Sparse),
        )

        store.keep(key, Direction.LeftToRight, index = 1, pictureBytes = 12_345L, zones = zones)
        val restored = store.of(key, Direction.LeftToRight)
        assertEquals(zones, restored[1]?.zones)
        assertEquals(12_345L, restored[1]?.pictureBytes)
    }

    @Test
    fun pdfDrawSizeAndPlanBasics() {
        assertEquals(ImageSize(1365, 2048), pixelSize(ImageSize(400, 600), FirstLongSidePx))
        assertEquals(FirstLongSidePx, boundedLongSide(1000))
        assertEquals(MaxLongSidePx, boundedLongSide(8000))
        assertTrue(needsDrawing(keptLongSide = null, askedLongSide = FirstLongSidePx))
        assertFalse(needsDrawing(keptLongSide = FirstLongSidePx, askedLongSide = FirstLongSidePx))
        assertTrue(needsDrawing(keptLongSide = FirstLongSidePx, askedLongSide = 3000))

        val plan = DrawPlan()
            .settled(listOf(1, 2))
            .sharpened(Drawing(1, 3000))
            .shown(0)
        assertEquals(Drawing(0, FirstLongSidePx), plan.next())
        val afterShown = plan.started(Drawing(0, FirstLongSidePx))
        assertEquals(Drawing(1, 3000), afterShown.next())
    }
}

private fun twoSideBySidePanels(width: Int, height: Int): PagePixels {
    val white = 0xFFFFFFFF.toInt()
    val black = 0xFF000000.toInt()
    val argb = IntArray(width * height) { white }
    fun fillRect(x0: Int, y0: Int, x1: Int, y1: Int) {
        for (y in y0 until y1) {
            val row = y * width
            for (x in x0 until x1) argb[row + x] = black
        }
    }
    fillRect(20, 20, 185, 580)
    fillRect(215, 20, 380, 580)
    return PagePixels(width, height, argb)
}
