package app.tfdn.lirelle.feature.history.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import app.tfdn.lirelle.core.history.model.DaySessionItem
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.history.currentLocaleTag
import app.tfdn.lirelle.feature.history.formatLongDate
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.stats_day_close
import app.tfdn.lirelle.feature.history.resources.stats_day_empty
import app.tfdn.lirelle.feature.history.resources.stats_day_summary
import app.tfdn.lirelle.feature.history.resources.stats_day_type_listen
import app.tfdn.lirelle.feature.history.resources.stats_day_type_read
import app.tfdn.lirelle.feature.history.resources.stats_day_untitled
import app.tfdn.lirelle.feature.history.resources.stats_error_day
import app.tfdn.lirelle.feature.history.resources.stats_retry
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal const val ActivityDayModalTag = "stats-day-modal"

private val DayDialogMaxWidth = 520.dp
private val DayDialogMaxHeight = 600.dp
private val DayDialogCorner = 28.dp

/** Modal showing all reading/listening sessions for one tapped heatmap day. */
@Composable
internal fun ActivityDayModal(
    state: DayDetailModalState,
    onRetry: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    if (LocalWindowWidthClass.current == WindowWidthClass.Expanded) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = DayDialogMaxWidth)
                    .heightIn(max = DayDialogMaxHeight)
                    .fillMaxWidth()
                    .testTag(ActivityDayModalTag),
                shape = RoundedCornerShape(DayDialogCorner),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                ActivityDayContent(state, onRetry, onDismiss, Modifier.padding(24.dp))
            }
        }
    } else {
        GripSheet(
            onDismissRequest = onDismiss,
            modifier = Modifier.testTag(ActivityDayModalTag),
        ) {
            ActivityDayContent(state, onRetry, onDismiss, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
}

@Composable
private fun ActivityDayContent(
    state: DayDetailModalState,
    onRetry: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dateLabel = formatLongDate(state.day, currentLocaleTag())

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = dateLabel,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )

        when {
            state.loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            state.error || state.detail == null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.stats_error_day),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(onClick = { onRetry(state.day) }) {
                    WrappingLabel(stringResource(Res.string.stats_retry))
                }
            }

            else -> {
                val detail = state.detail
                Text(
                    text = pluralStringResource(
                        Res.plurals.stats_day_summary,
                        detail.sessionsCount,
                        formatStatsDuration(detail.totalSeconds),
                        detail.sessionsCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (detail.sessions.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.stats_day_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        detail.sessions.forEach { session -> DaySessionRow(session) }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TextButton(onClick = onDismiss) {
                WrappingLabel(stringResource(Res.string.stats_day_close))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaySessionRow(session: DaySessionItem) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = session.bookTitle?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.stats_day_untitled),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(
                        if (session.isListening) Res.string.stats_day_type_listen else Res.string.stats_day_type_read,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = formatStatsDuration(session.durationSeconds),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
