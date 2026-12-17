package app.tfdn.lirelle.feature.comics.notes

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tfdn.lirelle.core.comics.layout.Spread
import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.core.reader.marks.MarkId
import app.tfdn.lirelle.feature.comics.ComicNotesButtonTag
import app.tfdn.lirelle.feature.comics.ComicSliderMarkersTag
import app.tfdn.lirelle.feature.comics.screen.ScreenUnderTest
import app.tfdn.lirelle.feature.comics.screen.openAlbum
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-w1280dp-h800dp")
class ComicNotesScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val screen = ScreenUnderTest()
    private val sampleTime = Instant.parse("2026-12-01T10:00:00Z")

    @Test
    fun `top bar hides notes button when not offered and shows it with scrubber markers when offered`() {
        screen.state = openAlbum()
        compose.setContent { screen.Content() }
        compose.waitForIdle()

        compose.onAllNodesWithTag(ComicNotesButtonTag).assertCountEquals(0)
        compose.onAllNodesWithTag(ComicSliderMarkersTag).assertCountEquals(0)

        val note = ComicPageNote(MarkId("n1"), page = 5, note = "Great art", HighlightColour.Blue.hex, sampleTime)
        screen.state = openAlbum().copy(notes = ComicNotesState(offered = true, canCreate = true, items = listOf(note)))
        compose.waitForIdle()

        compose.onNodeWithTag(ComicNotesButtonTag).assertIsDisplayed().performClick()
        compose.onNodeWithTag(ComicSliderMarkersTag).assertIsDisplayed()
        assertThat(screen.actions.calls).contains("openNotesSheet")
    }

    @Test
    fun `notes sheet lists notes, jumps on row tap, and wires add, edit, delete and undo`() {
        val note = ComicPageNote(
            id = MarkId("n1"),
            page = 11,
            note = "Rainy noir panel",
            color = HighlightColour.Yellow.hex,
            createdAt = sampleTime,
        )
        screen.state = openAlbum(twoPages = true).copy(
            spreads = listOf(Spread(11, 12)),
            spreadIndex = 0,
            notes = ComicNotesState(
                offered = true,
                canCreate = true,
                items = listOf(note),
                sheetOpen = true,
                undoDelete = MarkId("n0"),
            ),
        )
        compose.setContent { screen.Content() }
        compose.waitForIdle()

        compose.onNodeWithTag(ComicNotesSheetTag).assertIsDisplayed()
        compose.onNodeWithText("Notes · 1").assertIsDisplayed()
        compose.onNodeWithTag(ComicNotesAddButtonTag).assertIsDisplayed().performClick()
        compose.onNodeWithText("Page 12").assertIsDisplayed()
        compose.onNodeWithText("Rainy noir panel").performClick()
        compose.onNodeWithTag("comic-note-edit-n1").performClick()
        compose.onNodeWithTag("comic-note-delete-n1").performClick()
        compose.onNodeWithTag(ComicNotesUndoTag).assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()

        assertThat(screen.actions.calls).containsAtLeast(
            "startNewNote",
            "jumpToNote 11",
            "startEditNote n1",
            "deleteNote n1",
            "undoDeleteNote",
        )
    }

    @Test
    fun `editor shows two-page picker on spreads and disables Save when draft is blank`() {
        screen.state = openAlbum(twoPages = true).copy(
            notes = ComicNotesState(
                offered = true,
                canCreate = true,
                editor = ComicNoteEditorUi(
                    editId = null,
                    page = 11,
                    spreadPages = listOf(11, 12),
                    initialNote = "",
                    draft = "",
                    initialColor = HighlightColour.Yellow.hex,
                    color = HighlightColour.Yellow.hex,
                ),
            ),
        )
        compose.setContent { screen.Content() }
        compose.waitForIdle()

        compose.onNodeWithTag(ComicNoteEditorTag).assertIsDisplayed()
        compose.onNodeWithTag("comic-note-page-11").assertIsDisplayed()
        compose.onNodeWithTag("comic-note-page-12").assertIsDisplayed().performClick()
        compose.onNodeWithTag(ComicNoteSaveTag).assertIsNotEnabled()

        assertThat(screen.actions.calls).contains("selectNotePage 12")

        screen.state = screen.state.copy(
            notes = screen.state.notes.copy(
                editor = screen.state.notes.editor?.copy(draft = "Key clue"),
            ),
        )
        compose.waitForIdle()
        compose.onNodeWithTag(ComicNoteSaveTag).assertIsEnabled().performClick()
        assertThat(screen.actions.calls).contains("saveNote")
    }
}
