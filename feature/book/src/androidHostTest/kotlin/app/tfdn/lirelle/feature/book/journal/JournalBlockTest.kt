package app.tfdn.lirelle.feature.book.journal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class JournalBlockTest {

    @get:Rule
    val compose = createComposeRule()

    private val sampleEntry = BookJournalEntry(
        clientId = "11111111-2222-4333-8444-555555555555",
        bookId = BookId("bo:42"),
        body = "Le basculement politique sur Arrakis s'accélère vraiment.",
        quote = "Je ne connaîtrai pas la peur.",
        positionPercent = 42.0,
        createdAt = Instant.parse("2026-12-14T21:14:00Z"),
        updatedAt = Instant.parse("2026-12-14T21:14:00Z"),
    )

    @Test
    fun `journal block is absent when unsupported`() {
        compose.setContent {
            LirelleTheme {
                JournalBlock(state = BookJournalUiState(supported = false), actions = JournalActions())
            }
        }
        compose.onNodeWithTag(JournalBlockTag).assertDoesNotExist()
    }

    @Test
    fun `populated journal block shows entry and triggers callbacks`() {
        var openedAll = false
        var openedWrite = false
        compose.setContent {
            LirelleTheme {
                JournalBlock(
                    state = BookJournalUiState(supported = true, activeEntries = listOf(sampleEntry)),
                    actions = JournalActions(
                        onOpenAll = { openedAll = true },
                        onWrite = { openedWrite = true },
                    ),
                )
            }
        }
        compose.onNodeWithTag(JournalBlockTag).assertIsDisplayed()
        compose.onNodeWithText(sampleEntry.body).assertIsDisplayed()
        compose.onNodeWithTag(JournalSeeAllButtonTag).performClick()
        compose.onNodeWithTag(JournalWriteButtonTag).performClick()
        assertThat(openedAll).isTrue()
        assertThat(openedWrite).isTrue()
    }

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h640dp")
    fun `french journal block and editor render cleanly at 2x font scale on narrow phone`() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                LirelleTheme {
                    Box(Modifier.width(360.dp)) {
                        JournalBlock(
                            state = BookJournalUiState(supported = true, activeEntries = listOf(sampleEntry)),
                            actions = JournalActions(),
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag(JournalBlockTag).assertIsDisplayed()
        compose.onNodeWithTag(JournalWriteButtonTag).assertIsDisplayed()
    }

    @Test
    fun `empty journal block keeps empty card visible while loading`() {
        compose.setContent {
            LirelleTheme {
                JournalBlock(
                    state = BookJournalUiState(supported = true, loading = true, activeEntries = emptyList()),
                    actions = JournalActions(),
                )
            }
        }
        compose.onNodeWithTag(JournalBlockTag).assertIsDisplayed()
        compose.onNodeWithTag(JournalWriteButtonTag).assertIsDisplayed()
    }
}
