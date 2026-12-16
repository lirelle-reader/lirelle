package app.tfdn.lirelle.core.ui.journal

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class JournalEditorModalTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `shows chapter and percent pill with prefilled quote expanded`() {
        val state = JournalEditorState(
            clientId = "id-1",
            isEditing = false,
            body = "Great line.",
            quote = "We had to improvise.",
            quoteExpanded = true,
            capturedChapter = "Chapter 4",
            capturedPercent = 42.0,
        )
        rule.setContent {
            LirelleTheme {
                CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Compact) {
                    JournalEditorModal(
                        state = state,
                        onBodyChange = {},
                        onQuoteChange = {},
                        onToggleQuote = {},
                        onSave = {},
                        onDismiss = {},
                    )
                }
            }
        }

        rule.onNodeWithText("Chapter 4 · 42%").assertIsDisplayed()
        rule.onNodeWithTag(JournalQuoteInputTag).assertIsDisplayed()
        rule.onNodeWithTag(JournalSaveButtonTag).assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun `tablet dialog prefers time for audiobook entries and disables save when blank`() {
        val state = JournalEditorState(
            clientId = "id-2",
            isEditing = false,
            body = "   ",
            capturedChapter = "Chapter 4",
            capturedPercent = 34.0,
            capturedSeconds = 5820.0,
        )
        rule.setContent {
            LirelleTheme {
                CompositionLocalProvider(LocalWindowWidthClass provides WindowWidthClass.Expanded) {
                    JournalEditorModal(
                        state = state,
                        onBodyChange = {},
                        onQuoteChange = {},
                        onToggleQuote = {},
                        onSave = {},
                        onDismiss = {},
                        preferTimePosition = true,
                    )
                }
            }
        }

        rule.onNodeWithText("Chapter 4 · 1h 37").assertIsDisplayed()
        rule.onNodeWithTag(JournalSaveButtonTag).assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `renders cleanly at 2x font scale without overflow`() {
        val state = JournalEditorState(
            clientId = "id-3",
            isEditing = false,
            body = "Thought",
            capturedChapter = "Chapter 4",
            capturedPercent = 42.0,
            error = true,
        )
        rule.setContent {
            LirelleTheme {
                val base = LocalDensity.current
                CompositionLocalProvider(
                    LocalWindowWidthClass provides WindowWidthClass.Compact,
                    LocalDensity provides Density(base.density, fontScale = 2.0f),
                ) {
                    JournalEditorModal(
                        state = state,
                        onBodyChange = {},
                        onQuoteChange = {},
                        onToggleQuote = {},
                        onSave = {},
                        onDismiss = {},
                    )
                }
            }
        }

        rule.onNodeWithTag(JournalEditorModalTag).assertIsDisplayed()
        rule.onNodeWithTag(JournalBodyInputTag).assertIsDisplayed()
    }
}
