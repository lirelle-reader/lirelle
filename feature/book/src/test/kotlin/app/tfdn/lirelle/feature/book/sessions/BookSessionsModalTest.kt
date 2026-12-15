package app.tfdn.lirelle.feature.book.sessions

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.library.model.BookDailyMinutes
import app.tfdn.lirelle.core.library.model.BookProgressPoint
import app.tfdn.lirelle.core.library.model.BookSessionItem
import app.tfdn.lirelle.core.library.model.BookSessionType
import app.tfdn.lirelle.core.library.model.BookSessionsStats
import app.tfdn.lirelle.core.library.model.BookSourceSlice
import java.time.Instant
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class BookSessionsModalTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h640dp")
    fun `french sessions modal renders cleanly at 2x font scale on narrow phone`() {
        val today = LocalDate.now()
        val stats = BookSessionsStats(
            totalSessions = 15,
            totalSeconds = 11820L,
            avgDurationSeconds = 788L,
            longestSessionSeconds = 3240L,
            firstSessionAt = Instant.now().minusSeconds(86400L * 5),
            latestEndProgress = 64.0,
            paceProgressDelta = 40.0,
            paceDurationSeconds = 7200L,
            dailySummary = listOf(
                BookDailyMinutes(today.minusDays(2), 35),
                BookDailyMinutes(today.minusDays(1), 45),
                BookDailyMinutes(today, 25),
            ),
            progressPoints = listOf(
                BookProgressPoint(today.minusDays(2), 20.0),
                BookProgressPoint(today.minusDays(1), 45.0),
                BookProgressPoint(today, 64.0),
            ),
            bySource = listOf(BookSourceSlice("kobo", 10860L, 12)),
        )
        val item = BookSessionItem(
            id = 1L,
            startedAt = Instant.now(),
            endedAt = null,
            durationSeconds = 900L,
            progressDelta = 4.0,
            endProgress = 64.0,
            type = BookSessionType.Read,
            source = "android",
            deviceLabel = null,
            attemptId = 1L,
        )
        val state = BookSessionsUiState(
            sheetOpen = true,
            stats = stats,
            items = listOf(item),
            total = 15,
            page = 1,
        )

        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                LirelleTheme {
                    Box(Modifier.width(360.dp)) {
                        BookSessionsModal(
                            bookTitle = "Exit Strategy",
                            part = BookSessionsPart(state = state),
                        )
                    }
                }
            }
        }

        compose.onNodeWithTag(BookSessionsModalTag).assertIsDisplayed()
        compose.onNodeWithText("Historique de lecture").assertIsDisplayed()
    }
}
