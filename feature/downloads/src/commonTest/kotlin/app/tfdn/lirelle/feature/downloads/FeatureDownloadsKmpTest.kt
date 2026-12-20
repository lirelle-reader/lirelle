package app.tfdn.lirelle.feature.downloads

import app.tfdn.lirelle.core.downloads.QueueState
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.feature.downloads.resources.Res
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_cbz
import app.tfdn.lirelle.feature.downloads.resources.downloads_title
import app.tfdn.lirelle.feature.downloads.resources.more_downloads
import app.tfdn.lirelle.feature.downloads.settings.DownloadsSettingsState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import okio.Path.Companion.toPath

class FeatureDownloadsKmpTest {

    @Test
    fun emptyDownloadsUiStateIsMarkedLoadedAndEmpty() {
        val state = downloadsUiState(
            books = emptyList(),
            queue = QueueState(active = null, waiting = emptyList(), waitReason = null, leftBytes = null),
            kept = emptyMap(),
            storage = DeviceStorage(freeBytes = 10_000, totalBytes = 50_000),
        )
        assertTrue(state.loaded)
        assertTrue(state.isEmpty)
        assertEquals(10_000L, state.storage.freeBytes)
        assertEquals(50_000L, state.storage.totalBytes)
    }

    @Test
    fun coverAddressAppendsZeroMtimeWhenMissing() {
        val address = coverAddress("/nonexistent/lirelle-cover.jpg".toPath())
        assertEquals("file:///nonexistent/lirelle-cover.jpg#0", address)
    }

    @Test
    fun downloadsSettingsStateDefaultsAndComposeResourcesResolve() {
        val settings = DownloadsSettingsState()
        assertEquals(false, settings.allowMetered)
        assertEquals(0, settings.books)
        assertEquals(Res.string.downloads_format_cbz, formatNameRes(DownloadFormat.Text, TextName.Cbz))
        assertEquals("downloads_title", Res.string.downloads_title.key)
        assertEquals("more_downloads", Res.string.more_downloads.key)
    }
}
