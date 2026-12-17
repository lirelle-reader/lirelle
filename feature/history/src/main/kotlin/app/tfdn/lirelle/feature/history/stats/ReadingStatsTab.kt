package app.tfdn.lirelle.feature.history.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.history.model.ActivityOverview
import app.tfdn.lirelle.core.history.model.ActivityRhythm
import app.tfdn.lirelle.core.history.model.GenreTimeBreakdown
import app.tfdn.lirelle.core.history.model.GoalPaceStatus
import app.tfdn.lirelle.core.history.model.WeekdayRhythm
import app.tfdn.lirelle.feature.history.R
import app.tfdn.lirelle.feature.history.achievements.AchievementSummaryCard
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

internal const val HistoryTabBarTag = "history-tab-bar"
internal const val HistoryTabLogTag = "history-tab-log"
internal const val HistoryTabStatsTag = "history-tab-stats"
internal const val HistoryTabYearReviewTag = "history-tab-year-review"
internal const val StatsTabContentTag = "history-stats-content"
internal const val YearReviewTabContentTag = "history-year-review-content"
internal const val StatsHeatmapTag = "stats-heatmap"

private val StatsMaxWidth = 960.dp
private val CardCorner = 14.dp
private val AccentGold = Color(0xFFF2B544)
private val DarkBarMuted = Color(0xFF4F64A3)
private const val DarkSurfaceLuminanceThreshold = 0.5f
private val RhythmBarHeight = 76.dp
private const val SecondsPerMinute = 60L
private const val MaxGenresShown = 8
private const val PercentScale = 100.0
private val WeekdayOrder = listOf(1, 2, 3, 4, 5, 6, 0)
private val WeekdayLabelRes = listOf(
    R.string.stats_weekday_sun,
    R.string.stats_weekday_mon,
    R.string.stats_weekday_tue,
    R.string.stats_weekday_wed,
    R.string.stats_weekday_thu,
    R.string.stats_weekday_fri,
    R.string.stats_weekday_sat,
)

/** Bundles the Reading Statistics tab state and callbacks for [HistoryScreen]. */
class ReadingStatsPart(
    val state: ReadingStatsUiState = ReadingStatsUiState(),
    val onSelectTab: (HistoryTab) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onRetryGenres: () -> Unit = {},
    val onSelectYear: (Int) -> Unit = {},
    val onOpenDay: (LocalDate) -> Unit = {},
    val onCloseDay: () -> Unit = {},
    val onSelectReviewYear: (Int) -> Unit = {},
    val onRetryYearReview: () -> Unit = {},
)

/** Top-level tab strip (`History` | `Statistics` | `Review YYYY`) shown when statistics are supported. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryTabStrip(
    activeTab: HistoryTab,
    reviewYear: Int,
    onSelect: (HistoryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag(HistoryTabBarTag),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = activeTab == HistoryTab.Log,
            onClick = { onSelect(HistoryTab.Log) },
            label = { WrappingLabel(stringResource(R.string.history_tab_log)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            modifier = Modifier.testTag(HistoryTabLogTag),
        )
        FilterChip(
            selected = activeTab == HistoryTab.Stats,
            onClick = { onSelect(HistoryTab.Stats) },
            label = { WrappingLabel(stringResource(R.string.history_tab_stats)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            modifier = Modifier.testTag(HistoryTabStatsTag),
        )
        FilterChip(
            selected = activeTab == HistoryTab.YearReview,
            onClick = { onSelect(HistoryTab.YearReview) },
            label = { WrappingLabel(stringResource(R.string.history_tab_year_review, reviewYear)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            modifier = Modifier.testTag(HistoryTabYearReviewTag),
        )
    }
}

/** Main scrollable Statistics dashboard (1 column / 2×2 KPIs on phone, 4 KPIs + 2 columns on tablet landscape). */
@Composable
internal fun ReadingStatsTab(
    part: ReadingStatsPart,
    modifier: Modifier = Modifier,
    onOpenAchievements: () -> Unit = {},
) {
    val state = part.state
    val isExpanded = LocalWindowWidthClass.current == WindowWidthClass.Expanded

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag(StatsTabContentTag),
        contentAlignment = Alignment.TopCenter,
    ) {
        when {
            state.loading && state.overview == null -> Box(
                modifier = Modifier.padding(vertical = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            state.loadError && state.overview == null -> Column(
                modifier = Modifier
                    .widthIn(max = StatsMaxWidth)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.stats_error_load),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(onClick = part.onRefresh) {
                    WrappingLabel(stringResource(R.string.stats_retry))
                }
            }

            state.overview != null -> Column(
                modifier = Modifier
                    .widthIn(max = StatsMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SnapshotGrid(overview = state.overview, expanded = isExpanded)
                state.achievements?.let { catalogue ->
                    AchievementSummaryCard(
                        catalogue = catalogue,
                        onOpenAchievements = onOpenAchievements,
                    )
                }
                state.calendar?.let { calendar ->
                    HeatmapCard(
                        calendar = calendar,
                        loading = state.calendarLoading,
                        onSelectYear = part.onSelectYear,
                        onOpenDay = part.onOpenDay,
                    )
                }
                if (isExpanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        RhythmCard(rhythm = state.overview.rhythm, modifier = Modifier.weight(1f))
                        GenreTimeCard(
                            genres = state.genres,
                            genresError = state.genresError,
                            onRetryGenres = part.onRetryGenres,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    RhythmCard(rhythm = state.overview.rhythm)
                    GenreTimeCard(
                        genres = state.genres,
                        genresError = state.genresError,
                        onRetryGenres = part.onRetryGenres,
                    )
                }
            }
        }
    }

    state.dayModal?.let { modal ->
        ActivityDayModal(
            state = modal,
            onRetry = part.onOpenDay,
            onDismiss = part.onCloseDay,
        )
    }
}

@Composable
private fun SnapshotGrid(overview: ActivityOverview, expanded: Boolean) {
    val todayCard: @Composable (Modifier) -> Unit = { mod ->
        KpiCard(
            label = stringResource(R.string.stats_today),
            value = formatStatsDuration(overview.today.totalSeconds),
            detail = stringResource(
                R.string.stats_reading_listening,
                formatStatsDuration(overview.today.readingSeconds),
                formatStatsDuration(overview.today.listeningSeconds),
            ),
            modifier = mod,
        )
    }
    val prevWeek = overview.previousSevenDays.totalSeconds
    val weekDelta = if (prevWeek > 0L) {
        (((overview.lastSevenDays.totalSeconds - prevWeek).toDouble() / prevWeek.toDouble()) * PercentScale)
            .roundToInt()
    } else {
        null
    }
    val weekCard: @Composable (Modifier) -> Unit = { mod ->
        KpiCard(
            label = stringResource(R.string.stats_last_7_days),
            value = formatStatsDuration(overview.lastSevenDays.totalSeconds),
            detail = weekDelta?.let { delta ->
                if (delta >= 0) {
                    stringResource(R.string.stats_delta_up, delta)
                } else {
                    stringResource(R.string.stats_delta_down, delta)
                }
            },
            modifier = mod,
        )
    }
    val streakCard: @Composable (Modifier) -> Unit = { mod ->
        KpiCard(
            label = stringResource(R.string.stats_streak),
            value = pluralStringResource(R.plurals.stats_streak_days, overview.currentStreak, overview.currentStreak),
            detail = stringResource(R.string.stats_best_streak, overview.longestStreak),
            modifier = mod,
        )
    }
    val goal = overview.goal
    val goalBooks = goal.goalBooks
    val goalCard: @Composable (Modifier) -> Unit = { mod ->
        val goalLabel = if (goalBooks != null) {
            stringResource(R.string.stats_goal_year, goal.year)
        } else {
            stringResource(R.string.stats_books_ytd, goal.year)
        }
        val goalValue = if (goalBooks != null) {
            stringResource(R.string.stats_goal_progress, goal.completedBooks, goalBooks)
        } else {
            overview.completedBooksYtd.toString()
        }
        val statusText = when (goal.status) {
            GoalPaceStatus.Ahead -> stringResource(R.string.stats_goal_ahead)
            GoalPaceStatus.OnPace -> stringResource(R.string.stats_goal_on_pace)
            GoalPaceStatus.Behind -> stringResource(R.string.stats_goal_behind)
            null -> null
        }
        val goalDetail = if (goalBooks != null) {
            listOfNotNull(stringResource(R.string.stats_goal_projection, goal.projectedBooks), statusText)
                .joinToString(" · ")
        } else {
            null
        }
        KpiCard(label = goalLabel, value = goalValue, detail = goalDetail, modifier = mod)
    }

    if (expanded) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            todayCard(Modifier.weight(1f))
            weekCard(Modifier.weight(1f))
            streakCard(Modifier.weight(1f))
            goalCard(Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                todayCard(Modifier.weight(1f))
                weekCard(Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                streakCard(Modifier.weight(1f))
                goalCard(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    detail: String?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RhythmCard(rhythm: ActivityRhythm, modifier: Modifier = Modifier) {
    val byDay = rhythm.weekdays.associateBy { it.dayOfWeek }
    val maxSeconds = rhythm.weekdays.maxOfOrNull { it.averageSeconds } ?: 0L

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.stats_rhythm_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            val favLabel = rhythm.favoriteDayOfWeek?.let { stringResource(WeekdayLabelRes[it.coerceIn(0, 6)]) }
            val peakHour = rhythm.peakHour
            val subtitle = when {
                favLabel != null && peakHour != null ->
                    stringResource(R.string.stats_rhythm_peak, favLabel, peakHour)
                favLabel != null -> stringResource(R.string.stats_rhythm_favorite, favLabel)
                peakHour != null -> stringResource(R.string.stats_rhythm_hour, peakHour)
                else -> null
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (maxSeconds <= 0L) {
                Text(
                    text = stringResource(R.string.stats_rhythm_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                RhythmBars(
                    byDay = byDay,
                    maxSeconds = maxSeconds,
                    favoriteDayOfWeek = rhythm.favoriteDayOfWeek,
                )
            }
        }
    }
}

@Composable
private fun RhythmBars(
    byDay: Map<Int, WeekdayRhythm>,
    maxSeconds: Long,
    favoriteDayOfWeek: Int?,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < DarkSurfaceLuminanceThreshold
    val defaultBarColor = if (isDark) DarkBarMuted else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        WeekdayOrder.forEach { dayNum ->
            val seconds = byDay[dayNum]?.averageSeconds ?: 0L
            val fraction = (seconds.toFloat() / maxSeconds.toFloat()).coerceIn(0.06f, 1f)
            val barColor = if (dayNum == favoriteDayOfWeek) AccentGold else defaultBarColor
            val dayLabel = stringResource(WeekdayLabelRes[dayNum])
            val barDescription = stringResource(R.string.stats_rhythm_bar_a11y, dayLabel, formatStatsDuration(seconds))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) { contentDescription = barDescription },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(RhythmBarHeight),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(RhythmBarHeight * fraction)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(barColor),
                    )
                }
                Text(
                    text = dayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GenreTimeCard(
    genres: GenreTimeBreakdown?,
    genresError: Boolean,
    onRetryGenres: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val top = genres?.genres?.sortedByDescending { it.totalSeconds }?.take(MaxGenresShown).orEmpty()
    val maxSeconds = top.firstOrNull()?.totalSeconds ?: 0L

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.stats_genres_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            when {
                genresError && top.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.stats_genres_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(onClick = onRetryGenres) {
                        WrappingLabel(stringResource(R.string.stats_retry))
                    }
                }

                top.isEmpty() || maxSeconds <= 0L -> Text(
                    text = stringResource(R.string.stats_genres_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> {
                val isDark = MaterialTheme.colorScheme.surface.luminance() < DarkSurfaceLuminanceThreshold
                top.forEachIndexed { idx, item ->
                    val barColor = when {
                        idx == 0 -> AccentGold
                        isDark -> DarkBarMuted
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = item.genre,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatStatsDuration(item.totalSeconds),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (item.totalSeconds.toFloat() / maxSeconds.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                            drawStopIndicator = {},
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
internal fun formatStatsDuration(seconds: Long): String {
    if (seconds <= 0L) return stringResource(R.string.stats_duration_zero)
    val totalMinutes = (seconds / SecondsPerMinute).coerceAtLeast(1L)
    val hours = totalMinutes / SecondsPerMinute
    val minutes = totalMinutes % SecondsPerMinute
    return if (hours > 0L) {
        stringResource(R.string.stats_duration_hours_minutes, hours, minutes)
    } else {
        stringResource(R.string.stats_duration_minutes, minutes)
    }
}
