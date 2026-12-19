package app.tfdn.lirelle.feature.book.sessions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.BookSessionsStats
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.book.currentLocaleTag
import app.tfdn.lirelle.feature.book.formatShortDate
import app.tfdn.lirelle.feature.book.formatWeekdayShortDate
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.sessions_count_label
import app.tfdn.lirelle.feature.book.resources.sessions_empty
import app.tfdn.lirelle.feature.book.resources.sessions_error
import app.tfdn.lirelle.feature.book.resources.sessions_filter_all
import app.tfdn.lirelle.feature.book.resources.sessions_filter_listen
import app.tfdn.lirelle.feature.book.resources.sessions_filter_read
import app.tfdn.lirelle.feature.book.resources.sessions_load_more
import app.tfdn.lirelle.feature.book.resources.sessions_metric_avg
import app.tfdn.lirelle.feature.book.resources.sessions_metric_eta
import app.tfdn.lirelle.feature.book.resources.sessions_metric_longest
import app.tfdn.lirelle.feature.book.resources.sessions_metric_time_left
import app.tfdn.lirelle.feature.book.resources.sessions_metric_time_left_value
import app.tfdn.lirelle.feature.book.resources.sessions_metric_time_read
import app.tfdn.lirelle.feature.book.resources.sessions_metric_time_total
import app.tfdn.lirelle.feature.book.resources.sessions_modal_close
import app.tfdn.lirelle.feature.book.resources.sessions_modal_title
import app.tfdn.lirelle.feature.book.resources.sessions_retry
import app.tfdn.lirelle.feature.book.resources.sessions_scope_all
import app.tfdn.lirelle.feature.book.resources.sessions_scope_current
import app.tfdn.lirelle.feature.book.resources.sessions_source_duration
import app.tfdn.lirelle.feature.book.resources.sessions_summary_since
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal const val BookSessionsModalTag = "book-sessions-modal"
internal const val ReadingViewSessionsTag = "book-reading-view-sessions"

private val DialogMaxWidth = 680.dp
private val DialogMaxHeight = 640.dp
private val CardCorner = 14.dp

/** Bundles per-book sessions modal state and callbacks for `BookContent`. */
class BookSessionsPart(
    val state: BookSessionsUiState = BookSessionsUiState(),
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onSelectMedia: (SessionMediaFilter) -> Unit = {},
    val onSelectScope: (SessionReadScope) -> Unit = {},
)

/** Per-book Reading History modal: bottom sheet on phone, centered dialog on tablet landscape. */
@Composable
internal fun BookSessionsModal(
    bookTitle: String,
    part: BookSessionsPart,
) {
    val isExpanded = LocalWindowWidthClass.current == WindowWidthClass.Expanded
    if (isExpanded) {
        Dialog(
            onDismissRequest = part.onClose,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = DialogMaxWidth)
                    .heightIn(max = DialogMaxHeight)
                    .fillMaxWidth()
                    .testTag(BookSessionsModalTag),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                BookSessionsModalBody(bookTitle = bookTitle, part = part)
            }
        }
    } else {
        GripSheet(onDismissRequest = part.onClose) {
            BookSessionsModalBody(
                bookTitle = bookTitle,
                part = part,
                modifier = Modifier.testTag(BookSessionsModalTag),
            )
        }
    }
}

@Composable
private fun BookSessionsModalBody(
    bookTitle: String,
    part: BookSessionsPart,
    modifier: Modifier = Modifier,
) {
    val state = part.state
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.sessions_modal_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = bookTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = part.onClose) {
                WrappingLabel(stringResource(Res.string.sessions_modal_close))
            }
        }

        when {
            state.loading && state.stats == null -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            state.error && state.stats == null -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(Res.string.sessions_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(onClick = part.onRetry) {
                    WrappingLabel(stringResource(Res.string.sessions_retry))
                }
            }

            state.stats != null -> BookSessionsScrollContent(state = state, part = part)
        }
    }
}

@Composable
private fun BookSessionsScrollContent(
    state: BookSessionsUiState,
    part: BookSessionsPart,
) {
    val stats = state.stats ?: return
    val filtered = state.filteredItems
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SessionsSummaryCard(stats = stats)
        if (state.hasMultipleMediaTypes || state.mediaFilter != SessionMediaFilter.All || state.hasMultipleReads) {
            SessionsFilterBar(state = state, part = part)
        }
        if (filtered.isEmpty()) {
            Text(
                text = stringResource(Res.string.sessions_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            BookSessionTimeline(items = filtered)
        }
        if (state.hasMore) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (state.loadingMore) {
                    CircularProgressIndicator(modifier = Modifier.padding(8.dp))
                } else {
                    OutlinedButton(onClick = part.onLoadMore) {
                        WrappingLabel(stringResource(Res.string.sessions_load_more))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionsSummaryCard(stats: BookSessionsStats) {
    val localeTag = currentLocaleTag()
    val zone = remember { TimeZone.currentSystemDefault() }
    val estimate = remember(stats) { estimateBookPace(stats) }
    val sinceText = stats.firstSessionAt?.toLocalDateTime(zone)?.date?.let { date ->
        stringResource(Res.string.sessions_summary_since, formatShortDate(date, localeTag))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = sinceText.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = pluralStringResource(
                        Res.plurals.sessions_count_label,
                        stats.totalSessions,
                        stats.totalSessions,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SessionsMetricsRow(stats = stats, estimate = estimate)
            BookProgressChart(stats = stats, estimate = estimate)

            if (stats.bySource.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    stats.bySource.forEach { slice ->
                        Text(
                            text = stringResource(
                                Res.string.sessions_source_duration,
                                sourceLabel(slice.bucket),
                                formatSessionDuration(slice.totalSeconds),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionsMetricsRow(
    stats: BookSessionsStats,
    estimate: BookPaceEstimate?,
) {
    val localeTag = currentLocaleTag()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (estimate != null) {
            MetricColumn(
                value = formatSessionDuration(stats.totalSeconds),
                label = stringResource(Res.string.sessions_metric_time_read),
                highlight = false,
                modifier = Modifier.weight(1f),
            )
            MetricColumn(
                value = stringResource(
                    Res.string.sessions_metric_time_left_value,
                    formatSessionDuration(estimate.remainingSeconds),
                ),
                label = stringResource(Res.string.sessions_metric_time_left),
                highlight = true,
                modifier = Modifier.weight(1f),
            )
            estimate.estimatedFinishDate?.let { eta ->
                MetricColumn(
                    value = formatWeekdayShortDate(eta, localeTag),
                    label = stringResource(Res.string.sessions_metric_eta),
                    highlight = true,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            MetricColumn(
                value = formatSessionDuration(stats.totalSeconds),
                label = stringResource(Res.string.sessions_metric_time_total),
                highlight = false,
                modifier = Modifier.weight(1f),
            )
            MetricColumn(
                value = formatSessionDuration(stats.avgDurationSeconds),
                label = stringResource(Res.string.sessions_metric_avg),
                highlight = false,
                modifier = Modifier.weight(1f),
            )
            MetricColumn(
                value = formatSessionDuration(stats.longestSessionSeconds),
                label = stringResource(Res.string.sessions_metric_longest),
                highlight = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MetricColumn(
    value: String,
    label: String,
    highlight: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionsFilterBar(
    state: BookSessionsUiState,
    part: BookSessionsPart,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val chipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        if (state.hasMultipleMediaTypes || state.mediaFilter != SessionMediaFilter.All) {
            FilterChip(
                selected = state.mediaFilter == SessionMediaFilter.All,
                onClick = { part.onSelectMedia(SessionMediaFilter.All) },
                label = { WrappingLabel(stringResource(Res.string.sessions_filter_all)) },
                colors = chipColors,
            )
            FilterChip(
                selected = state.mediaFilter == SessionMediaFilter.Read,
                onClick = { part.onSelectMedia(SessionMediaFilter.Read) },
                label = { WrappingLabel(stringResource(Res.string.sessions_filter_read)) },
                colors = chipColors,
            )
            FilterChip(
                selected = state.mediaFilter == SessionMediaFilter.Listen,
                onClick = { part.onSelectMedia(SessionMediaFilter.Listen) },
                label = { WrappingLabel(stringResource(Res.string.sessions_filter_listen)) },
                colors = chipColors,
            )
        }
        if (state.hasMultipleReads) {
            val nextScope = if (state.readScope == SessionReadScope.Current) {
                SessionReadScope.All
            } else {
                SessionReadScope.Current
            }
            FilterChip(
                selected = state.readScope == SessionReadScope.Current,
                onClick = { part.onSelectScope(nextScope) },
                label = {
                    WrappingLabel(
                        stringResource(
                            if (state.readScope == SessionReadScope.Current) {
                                Res.string.sessions_scope_current
                            } else {
                                Res.string.sessions_scope_all
                            },
                        ),
                    )
                },
                colors = chipColors,
            )
        }
    }
}
