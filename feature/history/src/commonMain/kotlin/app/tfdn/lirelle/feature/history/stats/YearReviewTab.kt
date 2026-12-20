package app.tfdn.lirelle.feature.history.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.history.model.YearReview
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.stats_reading_listening
import app.tfdn.lirelle.feature.history.resources.stats_retry
import app.tfdn.lirelle.feature.history.resources.year_review_active_days
import app.tfdn.lirelle.feature.history.resources.year_review_books_finished
import app.tfdn.lirelle.feature.history.resources.year_review_empty
import app.tfdn.lirelle.feature.history.resources.year_review_error
import app.tfdn.lirelle.feature.history.resources.year_review_in_progress
import app.tfdn.lirelle.feature.history.resources.year_review_longest_streak
import app.tfdn.lirelle.feature.history.resources.year_review_pages
import app.tfdn.lirelle.feature.history.resources.year_review_personality_badge
import app.tfdn.lirelle.feature.history.resources.year_review_personality_daily_ritual_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_daily_ritual_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_default_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_default_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_devotee_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_devotee_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_early_bird_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_early_bird_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_explorer_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_explorer_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_free_spirit_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_free_spirit_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_listener_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_listener_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_marathoner_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_marathoner_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_night_owl_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_night_owl_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_page_turner_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_page_turner_title
import app.tfdn.lirelle.feature.history.resources.year_review_personality_weekender_desc
import app.tfdn.lirelle.feature.history.resources.year_review_personality_weekender_title
import app.tfdn.lirelle.feature.history.resources.year_review_total_time
import app.tfdn.lirelle.feature.history.resources.year_review_vs_previous
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val ReviewMaxWidth = 960.dp
private val ReviewCardCorner = 14.dp
private val HeroLightBg = Color(0xFF1F2A55)
private val HeroLightText = Color(0xFFFBF8F1)
private val HeroLightMuted = Color(0xFFD2D8EC)
private val HeroDarkBg = Color(0xFF1C2340)
private val HeroAccentGold = Color(0xFFF2B544)
private const val ReviewDarkThreshold = 0.5f

/** Scrollable annual retrospective tab (1 column on phone, 2-column grid on tablet landscape). */
@Composable
internal fun YearReviewTab(
    part: ReadingStatsPart,
    modifier: Modifier = Modifier,
) {
    val state = part.state
    val isExpanded = LocalWindowWidthClass.current == WindowWidthClass.Expanded

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag(YearReviewTabContentTag),
        contentAlignment = Alignment.TopCenter,
    ) {
        when {
            state.reviewLoading && state.yearReview == null -> Box(
                modifier = Modifier.padding(vertical = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            state.reviewError && state.yearReview == null -> Column(
                modifier = Modifier
                    .widthIn(max = ReviewMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.reviewAvailableYears.size > 1) {
                    YearSelectorHeader(
                        selectedYear = state.reviewYear,
                        availableYears = state.reviewAvailableYears,
                        partial = false,
                        loading = state.reviewLoading,
                        onSelectYear = part.onSelectReviewYear,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(Res.string.year_review_error, state.reviewYear),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(onClick = part.onRetryYearReview) {
                        WrappingLabel(stringResource(Res.string.stats_retry))
                    }
                }
            }

            state.yearReview != null -> YearReviewContent(
                review = state.yearReview,
                availableYears = state.reviewAvailableYears,
                loading = state.reviewLoading,
                expanded = isExpanded,
                onSelectYear = part.onSelectReviewYear,
            )
        }
    }
}

@Composable
private fun YearReviewContent(
    review: YearReview,
    availableYears: List<Int>,
    loading: Boolean,
    expanded: Boolean,
    onSelectYear: (Int) -> Unit,
) {
    val isEmpty = review.totals.sessions == 0 && review.totals.booksFinished == 0
    Column(
        modifier = Modifier
            .widthIn(max = ReviewMaxWidth)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        YearSelectorHeader(
            selectedYear = review.year,
            availableYears = availableYears,
            partial = review.partial,
            loading = loading,
            onSelectYear = onSelectYear,
        )
        if (isEmpty) {
            Text(
                text = stringResource(Res.string.year_review_empty, review.year),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            PersonalityHeroCard(review = review)
            YearTotalsGrid(review = review, expanded = expanded)
            MonthlyActivityCard(review = review)
            review.highlight?.let { YearHighlightCard(highlight = it) }
            YearRankingsSection(review = review, expanded = expanded)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearSelectorHeader(
    selectedYear: Int,
    availableYears: List<Int>,
    partial: Boolean,
    loading: Boolean,
    onSelectYear: (Int) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            availableYears.forEach { year ->
                FilterChip(
                    selected = year == selectedYear,
                    onClick = { onSelectYear(year) },
                    enabled = !loading,
                    label = { WrappingLabel(year.toString()) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                )
            }
        }
        if (partial) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = stringResource(Res.string.year_review_in_progress),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PersonalityHeroCard(review: YearReview) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < ReviewDarkThreshold
    val bg = if (isDark) HeroDarkBg else HeroLightBg
    val fg = if (isDark) MaterialTheme.colorScheme.onSurface else HeroLightText
    val muted = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else HeroLightMuted
    val border = if (isDark) BorderStroke(1.dp, HeroAccentGold.copy(alpha = 0.45f)) else null
    val (titleRes, descRes) = personalityStrings(review.personalityCode)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ReviewCardCorner),
        color = bg,
        border = border,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(Res.string.year_review_personality_badge, review.year),
                style = MaterialTheme.typography.labelMedium,
                color = HeroAccentGold,
            )
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.headlineSmall,
                color = fg,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = if (descRes == Res.string.year_review_personality_default_desc) {
                    stringResource(descRes, review.year)
                } else {
                    stringResource(descRes)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
            )
        }
    }
}

@Composable
private fun YearTotalsGrid(review: YearReview, expanded: Boolean) {
    val totals = review.totals
    val booksDetail = review.previousYear?.let { prev ->
        stringResource(Res.string.year_review_vs_previous, prev.booksFinished, prev.year)
    }
    val timeDetail = stringResource(
        Res.string.stats_reading_listening,
        formatStatsDuration(totals.readingSeconds),
        formatStatsDuration(totals.listeningSeconds),
    )
    val streakDetail = review.longestStreak?.let { streak ->
        stringResource(Res.string.year_review_longest_streak, streak.days)
    }

    val booksCard: @Composable (Modifier) -> Unit = { mod ->
        ReviewStatTile(
            label = stringResource(Res.string.year_review_books_finished),
            value = totals.booksFinished.toString(),
            detail = booksDetail,
            modifier = mod,
        )
    }
    val pagesCard: @Composable (Modifier) -> Unit = { mod ->
        ReviewStatTile(
            label = stringResource(Res.string.year_review_pages),
            value = totals.pages.toString(),
            detail = null,
            modifier = mod,
        )
    }
    val timeCard: @Composable (Modifier) -> Unit = { mod ->
        ReviewStatTile(
            label = stringResource(Res.string.year_review_total_time),
            value = formatStatsDuration(totals.totalSeconds),
            detail = timeDetail,
            modifier = mod,
        )
    }
    val daysCard: @Composable (Modifier) -> Unit = { mod ->
        ReviewStatTile(
            label = stringResource(Res.string.year_review_active_days),
            value = totals.activeDays.toString(),
            detail = streakDetail,
            modifier = mod,
        )
    }

    if (expanded) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            booksCard(Modifier.weight(1f))
            pagesCard(Modifier.weight(1f))
            timeCard(Modifier.weight(1f))
            daysCard(Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                booksCard(Modifier.weight(1f))
                pagesCard(Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                timeCard(Modifier.weight(1f))
                daysCard(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReviewStatTile(
    label: String,
    value: String,
    detail: String?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ReviewCardCorner),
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

@Suppress("CyclomaticComplexMethod")
private fun personalityStrings(code: String?): Pair<StringResource, StringResource> = when (code) {
    "night-owl" ->
        Res.string.year_review_personality_night_owl_title to Res.string.year_review_personality_night_owl_desc
    "early-bird" ->
        Res.string.year_review_personality_early_bird_title to Res.string.year_review_personality_early_bird_desc
    "marathoner" ->
        Res.string.year_review_personality_marathoner_title to Res.string.year_review_personality_marathoner_desc
    "listener" ->
        Res.string.year_review_personality_listener_title to Res.string.year_review_personality_listener_desc
    "explorer" ->
        Res.string.year_review_personality_explorer_title to Res.string.year_review_personality_explorer_desc
    "devotee" ->
        Res.string.year_review_personality_devotee_title to Res.string.year_review_personality_devotee_desc
    "daily-ritual" ->
        Res.string.year_review_personality_daily_ritual_title to Res.string.year_review_personality_daily_ritual_desc
    "page-turner" ->
        Res.string.year_review_personality_page_turner_title to Res.string.year_review_personality_page_turner_desc
    "weekender" ->
        Res.string.year_review_personality_weekender_title to Res.string.year_review_personality_weekender_desc
    "free-spirit" ->
        Res.string.year_review_personality_free_spirit_title to Res.string.year_review_personality_free_spirit_desc
    else ->
        Res.string.year_review_personality_default_title to Res.string.year_review_personality_default_desc
}
