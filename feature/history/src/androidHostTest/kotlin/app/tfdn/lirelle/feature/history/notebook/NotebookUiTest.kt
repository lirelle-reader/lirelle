package app.tfdn.lirelle.feature.history.notebook

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.testing.DeviceRule
import app.tfdn.lirelle.core.testing.FakeNotebookRepository
import app.tfdn.lirelle.core.testing.assertAllTextFits
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotebookUiTest(
    language: String,
    private val width: Int,
    fontScale: Float,
) {

    @get:Rule(order = 0)
    val device = DeviceRule(qualifiers = "$language-w${width}dp-h800dp-xhdpi", fontScale = fontScale)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val widthClass: WindowWidthClass
        get() = if (width >= 840) WindowWidthClass.Expanded else WindowWidthClass.Compact

    private val sampleState = NotebookUiState(
        supported = true,
        overview = FakeNotebookRepository.sampleOverview(),
        entries = FakeNotebookRepository.sampleEntriesPage().items,
        entryBooks = FakeNotebookRepository.sampleBooksMap(),
        books = FakeNotebookRepository.sampleBooksPage().items,
        reviewDeck = FakeNotebookRepository.sampleReviewDeck(),
        onThisDay = FakeNotebookRepository.sampleOnThisDay(),
        colorNames = FakeNotebookRepository.sampleColorNames(),
    )

    @Test
    fun `notebook entries screen fits without text overflow`() {
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    NotebookScreen(
                        state = sampleState,
                        actions = NotebookScreenActions(),
                        onBack = {},
                        onOpenBook = {},
                    )
                }
            }
        }
        compose.onNodeWithTag(NotebookScreenTag).assertIsDisplayed()
        compose.assertAllTextFits()
    }

    @Test
    fun `notebook review tab fits without text overflow`() {
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    NotebookScreen(
                        state = sampleState.copy(activeTab = NotebookTab.Review),
                        actions = NotebookScreenActions(),
                        onBack = {},
                        onOpenBook = {},
                    )
                }
            }
        }
        compose.onNodeWithTag(NotebookScreenTag).assertIsDisplayed()
        compose.assertAllTextFits()
    }

    @Test
    fun `color editor content fits without text overflow`() {
        compose.setContent {
            CompositionLocalProvider(LocalWindowWidthClass provides widthClass) {
                LirelleTheme {
                    NotebookColorEditorContent(
                        hexes = BuiltInHighlightHexes,
                        initialNames = FakeNotebookRepository.sampleColorNames(),
                        saving = false,
                        error = false,
                        onSave = {},
                    )
                }
            }
        }
        compose.onNodeWithTag(NotebookColorEditorTag).assertIsDisplayed()
        compose.assertAllTextFits()
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0}, {1} dp, font scale {2}")
        fun conditions(): List<Array<Any>> = listOf(
            arrayOf("en", 360, 1.0f),
            arrayOf("fr", 360, 2.0f),
            arrayOf("fr", 900, 1.5f),
        )
    }
}
