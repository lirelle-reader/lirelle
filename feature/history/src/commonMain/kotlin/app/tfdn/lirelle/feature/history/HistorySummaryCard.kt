package app.tfdn.lirelle.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.history.model.HistoryCapabilities
import app.tfdn.lirelle.core.history.model.ReadingGoal
import app.tfdn.lirelle.core.history.model.ReadingRecord
import app.tfdn.lirelle.core.history.model.ReadingSummary
import app.tfdn.lirelle.core.history.model.ReadingTotals
import app.tfdn.lirelle.core.history.model.RecordKind
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.history_duration_hours
import app.tfdn.lirelle.feature.history.resources.history_duration_minutes
import app.tfdn.lirelle.feature.history.resources.history_goal
import app.tfdn.lirelle.feature.history.resources.history_record_days
import app.tfdn.lirelle.feature.history.resources.history_record_fastest
import app.tfdn.lirelle.feature.history.resources.history_record_longest_book
import app.tfdn.lirelle.feature.history.resources.history_record_longest_read
import app.tfdn.lirelle.feature.history.resources.history_record_most_reread
import app.tfdn.lirelle.feature.history.resources.history_record_pages
import app.tfdn.lirelle.feature.history.resources.history_record_rate
import app.tfdn.lirelle.feature.history.resources.history_record_times
import app.tfdn.lirelle.feature.history.resources.history_total_books
import app.tfdn.lirelle.feature.history.resources.history_total_days
import app.tfdn.lirelle.feature.history.resources.history_total_pages
import app.tfdn.lirelle.feature.history.resources.history_total_rating
import app.tfdn.lirelle.feature.history.resources.history_total_reads
import app.tfdn.lirelle.feature.history.resources.history_total_time
import kotlin.math.roundToInt
import kotlin.time.Duration
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val ThreeColumnThreshold = 260.dp
private val RingSize = 56.dp
private const val NoValue = "—"
private const val SecondsPerMinute = 60L
private const val ThreeColumns = 3
private const val TwoColumns = 2
private const val MaxFontScaleForThree = 1.3f

/** The period's totals and records, showing only what the source counts ([capabilities]). */
@Composable
internal fun SummaryCard(summary: ReadingSummary, capabilities: HistoryCapabilities) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        val goal = summary.goal
        val sideBySide = goal != null && LocalDensity.current.fontScale <= MaxFontScaleForThree
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (sideBySide) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GoalRing(goal)
                    TotalsGrid(summary.totals, capabilities, Modifier.weight(1f))
                }
            } else {
                goal?.let { GoalRing(it) }
                TotalsGrid(summary.totals, capabilities)
            }
            goal?.let {
                Text(
                    text = stringResource(Res.string.history_goal, it.reached, it.target),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val records = summary.records.filter { capabilities.pages || !it.kind.inPages }
            if (records.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                records.forEach { RecordLine(it) }
            }
        }
    }
}

@Composable
private fun GoalRing(goal: ReadingGoal) {
    val fraction = if (goal.target > 0) (goal.reached.toFloat() / goal.target).coerceIn(0f, 1f) else 0f
    CircularProgressIndicator(
        progress = { fraction },
        modifier = Modifier.size(RingSize),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
}

/**
 * The totals as cells. A cell the source cannot fill is left out rather than shown as 0 or a dash: Reads without
 * rereads (it always equals Books), Pages without a count of pages, Rating without ratings.
 */
@Composable
private fun TotalsGrid(totals: ReadingTotals, capabilities: HistoryCapabilities, modifier: Modifier = Modifier) {
    val fontScale = LocalDensity.current.fontScale
    val localeTag = currentLocaleTag()
    val cells = listOfNotNull(
        (Res.string.history_total_reads to totals.reads.toString()).takeIf { capabilities.rereads },
        Res.string.history_total_books to totals.books.toString(),
        (Res.string.history_total_pages to totals.pages.toString()).takeIf { capabilities.pages },
        Res.string.history_total_time to durationText(totals.duration),
        Res.string.history_total_days to totals.daysRead.toString(),
        (
            Res.string.history_total_rating to
                (totals.averageRating?.let { formatOneDecimal(it, localeTag) } ?: NoValue)
            ).takeIf { capabilities.rating },
    )
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val roomy = maxWidth >= ThreeColumnThreshold && fontScale <= MaxFontScaleForThree
        val columns = if (roomy) ThreeColumns else TwoColumns
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cells.chunked(columns).forEach { line ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { (label, value) ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = value, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = stringResource(label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    repeat(columns - line.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RecordLine(record: ReadingRecord) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Text(
            text = stringResource(recordLabel(record.kind)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f),
        )
        FlowRow(modifier = Modifier.weight(0.6f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = record.title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = recordValue(record),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
            )
        }
    }
}

/** Whether the record's value counts pages (the longest book, the fastest read in pages a day). */
private val RecordKind.inPages: Boolean get() = this == RecordKind.LongestBook || this == RecordKind.Fastest

private fun recordLabel(kind: RecordKind): StringResource = when (kind) {
    RecordKind.LongestBook -> Res.string.history_record_longest_book
    RecordKind.MostReread -> Res.string.history_record_most_reread
    RecordKind.LongestRead -> Res.string.history_record_longest_read
    RecordKind.Fastest -> Res.string.history_record_fastest
}

/** The record's value in its unit: pages, a count of reads, calendar days spanned, or pages per day. */
@Composable
private fun recordValue(record: ReadingRecord): String {
    val count = record.value.roundToInt()
    return when (record.kind) {
        RecordKind.LongestBook -> pluralStringResource(Res.plurals.history_record_pages, count, count)
        RecordKind.MostReread -> pluralStringResource(Res.plurals.history_record_times, count, count)
        RecordKind.LongestRead -> pluralStringResource(Res.plurals.history_record_days, count, count)
        RecordKind.Fastest -> stringResource(Res.string.history_record_rate, count)
    }
}

/** Whole hours, or minutes below the hour. */
@Composable
internal fun durationText(duration: Duration): String {
    val hours = duration.inWholeHours.toInt()
    return if (hours > 0 || duration.inWholeSeconds < SecondsPerMinute) {
        stringResource(Res.string.history_duration_hours, hours)
    } else {
        stringResource(Res.string.history_duration_minutes, duration.inWholeMinutes.toInt())
    }
}
