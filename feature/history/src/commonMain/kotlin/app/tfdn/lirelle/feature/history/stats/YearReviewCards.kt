package app.tfdn.lirelle.feature.history.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.history.model.YearReview
import app.tfdn.lirelle.core.history.model.YearReviewHighlight
import app.tfdn.lirelle.feature.history.currentLocaleTag
import app.tfdn.lirelle.feature.history.formatMonthFullStandalone
import app.tfdn.lirelle.feature.history.formatMonthNarrowStandalone
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.stats_day_untitled
import app.tfdn.lirelle.feature.history.resources.stats_rhythm_bar_a11y
import app.tfdn.lirelle.feature.history.resources.year_review_books_count
import app.tfdn.lirelle.feature.history.resources.year_review_busiest_month
import app.tfdn.lirelle.feature.history.resources.year_review_highlight_title
import app.tfdn.lirelle.feature.history.resources.year_review_months_title
import app.tfdn.lirelle.feature.history.resources.year_review_top_authors_title
import app.tfdn.lirelle.feature.history.resources.year_review_top_books_title
import app.tfdn.lirelle.feature.history.resources.year_review_top_genres_title
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val CardCornerRadius = 14.dp
private val MonthBarHeight = 76.dp
private val ReviewAccentGold = Color(0xFFF2B544)
private val ReviewDarkBarMuted = Color(0xFF4F64A3)
private const val LuminanceThreshold = 0.5f
private const val MonthsInYear = 12

@Composable
internal fun MonthlyActivityCard(review: YearReview) {
    val byMonth = review.months.associateBy { it.month }
    val maxSeconds = review.months.maxOfOrNull { it.totalSeconds } ?: 0L
    if (maxSeconds <= 0L) return

    val localeTag = currentLocaleTag()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < LuminanceThreshold
    val defaultBarColor = if (isDark) ReviewDarkBarMuted else MaterialTheme.colorScheme.primary
    val busiestName = review.busiestMonth?.takeIf { it in 1..MonthsInYear }?.let { monthNum ->
        formatMonthFullStandalone(monthNum, localeTag)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCornerRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(Res.string.year_review_months_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (busiestName != null) {
                Text(
                    text = stringResource(Res.string.year_review_busiest_month, busiestName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (monthNum in 1..MonthsInYear) {
                    val seconds = byMonth[monthNum]?.totalSeconds ?: 0L
                    val fraction = if (seconds > 0L) {
                        (seconds.toFloat() / maxSeconds.toFloat()).coerceIn(0.06f, 1f)
                    } else {
                        0.03f
                    }
                    val barColor = if (monthNum == review.busiestMonth) ReviewAccentGold else defaultBarColor
                    val narrowLabel = formatMonthNarrowStandalone(monthNum, localeTag)
                    val fullLabel = formatMonthFullStandalone(monthNum, localeTag)
                    val barDescription = stringResource(
                        Res.string.stats_rhythm_bar_a11y,
                        fullLabel,
                        formatStatsDuration(seconds),
                    )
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
                                .height(MonthBarHeight),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(MonthBarHeight * fraction)
                                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                    .background(barColor),
                            )
                        }
                        Text(
                            text = narrowLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun YearHighlightCard(highlight: YearReviewHighlight) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCornerRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(Res.string.year_review_highlight_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(ReviewAccentGold),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = highlight.text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                    )
                    val note = highlight.note
                    if (!note.isNullOrBlank()) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val attribution = listOfNotNull(
                        highlight.bookTitle?.takeIf { it.isNotBlank() },
                        highlight.bookAuthors.takeIf { it.isNotEmpty() }?.joinToString(", "),
                    ).joinToString(" — ")
                    if (attribution.isNotBlank()) {
                        Text(
                            text = attribution,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun YearRankingsSection(review: YearReview, expanded: Boolean) {
    val booksCard: (@Composable (Modifier) -> Unit)? = review.topBooks.takeIf { it.isNotEmpty() }?.let { books ->
        { mod ->
            RankedBarCard(
                title = stringResource(Res.string.year_review_top_books_title),
                items = books.map { b ->
                    RankedBarRow(
                        label = b.title?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.stats_day_untitled),
                        subtitle = b.authors.takeIf { it.isNotEmpty() }?.joinToString(", "),
                        seconds = b.totalSeconds,
                    )
                },
                modifier = mod,
            )
        }
    }
    val authorsCard: (@Composable (Modifier) -> Unit)? = review.topAuthors.takeIf { it.isNotEmpty() }?.let { authors ->
        { mod ->
            RankedBarCard(
                title = stringResource(Res.string.year_review_top_authors_title),
                items = authors.map { a ->
                    RankedBarRow(
                        label = a.name,
                        subtitle = pluralStringResource(Res.plurals.year_review_books_count, a.books, a.books),
                        seconds = a.totalSeconds,
                    )
                },
                modifier = mod,
            )
        }
    }
    val genresCard: (@Composable (Modifier) -> Unit)? = review.topGenres.takeIf { it.isNotEmpty() }?.let { genres ->
        { mod ->
            RankedBarCard(
                title = stringResource(Res.string.year_review_top_genres_title),
                items = genres.map { g ->
                    RankedBarRow(
                        label = g.name,
                        subtitle = pluralStringResource(Res.plurals.year_review_books_count, g.books, g.books),
                        seconds = g.totalSeconds,
                    )
                },
                modifier = mod,
            )
        }
    }

    val cards = listOfNotNull(booksCard, authorsCard, genresCard)
    if (expanded && cards.size >= 2) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            cards.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    pair.forEach { card -> card(Modifier.weight(1f)) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            cards.forEach { card -> card(Modifier.fillMaxWidth()) }
        }
    }
}

private data class RankedBarRow(
    val label: String,
    val subtitle: String?,
    val seconds: Long,
)

@Composable
private fun RankedBarCard(
    title: String,
    items: List<RankedBarRow>,
    modifier: Modifier = Modifier,
) {
    val maxSeconds = items.maxOfOrNull { it.seconds } ?: 0L
    val isDark = MaterialTheme.colorScheme.surface.luminance() < LuminanceThreshold
    val secondaryBar = if (isDark) ReviewDarkBarMuted else MaterialTheme.colorScheme.primary

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCornerRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            items.forEachIndexed { idx, item ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = item.label, style = MaterialTheme.typography.bodyMedium)
                            if (!item.subtitle.isNullOrBlank()) {
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = formatStatsDuration(item.seconds),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (maxSeconds > 0L) {
                        LinearProgressIndicator(
                            progress = { (item.seconds.toFloat() / maxSeconds.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = if (idx == 0) ReviewAccentGold else secondaryBar,
                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                            drawStopIndicator = {},
                        )
                    }
                }
            }
        }
    }
}
