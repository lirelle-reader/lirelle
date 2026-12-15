package app.tfdn.lirelle.feature.history.stats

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
import app.tfdn.lirelle.core.history.model.ActivityCalendar
import app.tfdn.lirelle.core.history.model.ActivityDayPoint
import app.tfdn.lirelle.core.history.model.ActivityGoal
import app.tfdn.lirelle.core.history.model.ActivityOverview
import app.tfdn.lirelle.core.history.model.ActivityRhythm
import app.tfdn.lirelle.core.history.model.DurationBreakdown
import app.tfdn.lirelle.core.history.model.GenreTimeBreakdown
import app.tfdn.lirelle.core.history.model.GenreTimeItem
import app.tfdn.lirelle.core.history.model.GoalPaceStatus
import app.tfdn.lirelle.core.history.model.WeekdayRhythm
import app.tfdn.lirelle.core.history.model.YearReview
import app.tfdn.lirelle.core.history.model.YearReviewAuthorEntry
import app.tfdn.lirelle.core.history.model.YearReviewBookEntry
import app.tfdn.lirelle.core.history.model.YearReviewGenreEntry
import app.tfdn.lirelle.core.history.model.YearReviewHighlight
import app.tfdn.lirelle.core.history.model.YearReviewMonth
import app.tfdn.lirelle.core.history.model.YearReviewPrevious
import app.tfdn.lirelle.core.history.model.YearReviewStreak
import app.tfdn.lirelle.core.history.model.YearReviewTotals
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ReadingStatsTabTest {

    @get:Rule
    val compose = createComposeRule()

    private val sampleState = ReadingStatsUiState(
        supported = true,
        activeTab = HistoryTab.Stats,
        overview = ActivityOverview(
            today = DurationBreakdown(totalSeconds = 2520, readingSeconds = 1800, listeningSeconds = 720),
            lastSevenDays = DurationBreakdown(
                totalSeconds = 22500,
                readingSeconds = 18000,
                listeningSeconds = 4500,
            ),
            previousSevenDays = DurationBreakdown(
                totalSeconds = 19000,
                readingSeconds = 15000,
                listeningSeconds = 4000,
            ),
            currentStreak = 14,
            longestStreak = 29,
            completedBooksYtd = 19,
            calendar = ActivityCalendar(
                year = 2026,
                availableYears = listOf(2026, 2025),
                days = listOf(ActivityDayPoint(LocalDate.of(2026, 12, 14), 1800, 1800, 0, 2)),
            ),
            goal = ActivityGoal(
                year = 2026,
                goalBooks = 24,
                completedBooks = 19,
                projectedBooks = 20,
                status = GoalPaceStatus.OnPace,
            ),
            rhythm = ActivityRhythm(
                weekdays = listOf(WeekdayRhythm(0, 3600, 12), WeekdayRhythm(1, 1800, 6)),
                favoriteDayOfWeek = 0,
                peakHour = 22,
            ),
        ),
        calendar = ActivityCalendar(
            year = 2026,
            availableYears = listOf(2026, 2025),
            days = listOf(ActivityDayPoint(LocalDate.of(2026, 12, 14), 1800, 1800, 0, 2)),
        ),
        genres = GenreTimeBreakdown(3600, listOf(GenreTimeItem("Science-fiction", 3600))),
    )

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h640dp")
    fun `french stats tab renders cleanly at 2x font scale on narrow phone`() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                LirelleTheme {
                    Box(Modifier.width(360.dp)) {
                        ReadingStatsTab(part = ReadingStatsPart(state = sampleState))
                    }
                }
            }
        }
        compose.onNodeWithTag(StatsTabContentTag).assertIsDisplayed()
        compose.onNodeWithText("19 / 24").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h640dp")
    fun `french year review tab renders cleanly at 2x font scale on narrow phone`() {
        val reviewState = ReadingStatsUiState(
            supported = true,
            activeTab = HistoryTab.YearReview,
            reviewYear = 2026,
            reviewAvailableYears = listOf(2026, 2025),
            yearReview = YearReview(
                year = 2026,
                partial = true,
                throughDay = LocalDate.of(2026, 12, 15),
                totals = YearReviewTotals(19, 20, 1, 6420, 500000, 400000, 100000, 114, 773, 28, 12, 4),
                previousYear = YearReviewPrevious(2025, 12, 300000),
                months = listOf(YearReviewMonth(11, 72000, 60000, 12000, 4)),
                busiestMonth = 11,
                busiestWeekday = 0,
                busiestHour = 22,
                longestStreak = YearReviewStreak(114, LocalDate.of(2026, 8, 24), LocalDate.of(2026, 12, 15)),
                topBooks = listOf(YearReviewBookEntry(null, "Dune", listOf("Frank Herbert"), 36000)),
                topGenres = listOf(YearReviewGenreEntry("Science-fiction", 180000, 9)),
                topAuthors = listOf(YearReviewAuthorEntry("Frank Herbert", 72000, 2)),
                highlight = YearReviewHighlight(
                    text = "Fear is the mind-killer.",
                    note = null,
                    chapterTitle = null,
                    bookTitle = "Dune",
                    bookAuthors = listOf("Frank Herbert"),
                ),
                personalityCode = "night-owl",
            ),
        )
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2.0f)) {
                LirelleTheme {
                    Box(Modifier.width(360.dp)) {
                        YearReviewTab(part = ReadingStatsPart(state = reviewState))
                    }
                }
            }
        }
        compose.onNodeWithTag(YearReviewTabContentTag).assertIsDisplayed()
        compose.onNodeWithText("Oiseau de nuit").assertIsDisplayed()
    }
}
