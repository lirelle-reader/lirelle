package app.tfdn.lirelle.feature.player

import app.tfdn.lirelle.core.audio.settings.PlayerSettings
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import app.tfdn.lirelle.feature.player.controller.SessionChapter
import app.tfdn.lirelle.feature.player.controller.SessionSnapshot
import app.tfdn.lirelle.feature.player.controller.playerUiState
import app.tfdn.lirelle.feature.player.controller.timeLeft
import app.tfdn.lirelle.feature.player.resources.Res
import app.tfdn.lirelle.feature.player.resources.player_chapters
import app.tfdn.lirelle.feature.player.resources.player_play
import app.tfdn.lirelle.feature.player.resources.player_speed_value
import app.tfdn.lirelle.feature.player.service.PlayerSessionExtras
import app.tfdn.lirelle.feature.player.service.SessionBook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FeaturePlayerKmpTest {

    @Test
    fun clockTimeFormatsMinutesAndHours() {
        assertEquals("0:00", clockTime(0L))
        assertEquals("0:05", clockTime(5_000L))
        assertEquals("12:04", clockTime((12 * 60 + 4) * 1_000L))
        assertEquals("1:02:03", clockTime((3600 + 2 * 60 + 3) * 1_000L))
    }

    @Test
    fun speedShortcutsContainStandardSteps() {
        assertTrue(1f in SpeedShortcuts)
        assertTrue(1.5f in SpeedShortcuts)
        assertTrue(2f in SpeedShortcuts)
        assertEquals(SpeedShortcuts.sorted(), SpeedShortcuts)
    }

    @Test
    fun playerUiStateMapsSessionSnapshot() {
        val book = SessionBook(
            id = BookId("42"),
            title = "The Long Road",
            authors = listOf("Anne Verlaine"),
            narrators = listOf("Thomas Rivière"),
            coverUrl = null,
            totalMs = 600_000L,
        )
        val snapshot = SessionSnapshot(
            extras = PlayerSessionExtras(book = book),
            chapters = listOf(
                SessionChapter("Chapter 1", startMs = 0L, endMs = 300_000L),
                SessionChapter("Chapter 2", startMs = 300_000L, endMs = 600_000L),
            ),
            chapterIndex = 1,
            positionMs = 60_000L,
            playWhenReady = true,
            speed = 2f,
        )
        val ui: PlayerUiState = playerUiState(
            session = snapshot,
            newer = null,
            end = app.tfdn.lirelle.feature.player.controller.EndPanelState(),
            settings = PlayerSettings(),
        )
        assertEquals(BookId("42"), ui.bookId)
        assertEquals("The Long Road", ui.title)
        assertEquals("Chapter 2", ui.chapterTitle)
        assertEquals(360_000L, ui.bookTimeMs)
        assertEquals(120_000L, ui.bookTimeLeftMs)
        assertEquals(120_000L, timeLeft(600_000L, 360_000L, 2f))
        assertTrue(ui.playing)
        assertFalse(ui.narrating)
    }

    @Test
    fun composeResourcesExposePlayerStrings() {
        assertNotNull(Res.string.player_play)
        assertNotNull(Res.string.player_chapters)
        assertNotNull(Res.string.player_speed_value)
    }
}
