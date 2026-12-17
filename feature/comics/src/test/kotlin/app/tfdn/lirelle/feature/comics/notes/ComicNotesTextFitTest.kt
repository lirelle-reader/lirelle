package app.tfdn.lirelle.feature.comics.notes

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tfdn.lirelle.core.comics.layout.Spread
import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.core.reader.marks.MarkId
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.assertAllTextFits
import app.tfdn.lirelle.feature.comics.screen.ScreenUnderTest
import app.tfdn.lirelle.feature.comics.screen.deviceCases
import app.tfdn.lirelle.feature.comics.screen.openAlbum
import kotlin.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.GraphicsMode

/** Verifies comic notes sheet and editor labels never overflow across widths, languages, and font scales. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComicNotesTextFitTest(screenSize: String, language: String, fontScale: Float) {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "$language-$screenSize", fontScale = fontScale)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val screen = ScreenUnderTest()
    private val sampleTime = Instant.parse("2026-12-01T10:00:00Z")

    @Test
    fun `notes sheet fits cleanly`() {
        val notes = listOf(
            ComicPageNote(MarkId("n1"), 11, "Shadow play in the lower panel.", HighlightColour.Blue.hex, sampleTime),
            ComicPageNote(MarkId("n2"), 27, "Newspaper clue on the desk.", HighlightColour.Green.hex, sampleTime),
        )
        screen.state = openAlbum(twoPages = true).copy(
            spreads = listOf(Spread(11, 12)),
            spreadIndex = 0,
            notes = ComicNotesState(offered = true, canCreate = true, items = notes, sheetOpen = true),
        )
        compose.setContent { screen.Content() }
        compose.waitForIdle()
        compose.assertAllTextFits(unbreakable = setOf(screen.state.title))
    }

    @Test
    fun `two-page note editor fits cleanly`() {
        screen.state = openAlbum(twoPages = true).copy(
            notes = ComicNotesState(
                offered = true,
                canCreate = true,
                editor = ComicNoteEditorUi(
                    editId = null,
                    page = 11,
                    spreadPages = listOf(11, 12),
                    initialNote = "",
                    draft = "Note text on spread",
                    initialColor = HighlightColour.Yellow.hex,
                    color = HighlightColour.Yellow.hex,
                ),
            ),
        )
        compose.setContent { screen.Content() }
        compose.waitForIdle()
        compose.assertAllTextFits(unbreakable = setOf(screen.state.title))
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0} {1} x{2}")
        fun cases(): List<Array<Any>> = deviceCases()
    }
}
