package app.tfdn.lirelle.feature.book.journal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import app.tfdn.lirelle.core.library.model.BookJournalStatus
import app.tfdn.lirelle.feature.book.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

internal const val JournalBlockTag = "book-journal-block"
internal const val JournalWriteButtonTag = "book-journal-write"
internal const val JournalSeeAllButtonTag = "book-journal-see-all"

private const val PreviewCount = 2
private const val PreviewBodyMaxLines = 3
private const val PreviewQuoteMaxLines = 2
private const val SecondsPerHour = 3600
private const val SecondsPerMinute = 60
private val QuoteBarColor = Color(0xFFF2B544)
private val CardCorner = 12.dp
private val QuoteBarWidth = 3.dp

/** Callbacks for the create/edit journal modal. */
class JournalEditorActions(
    val onBodyChange: (String) -> Unit = {},
    val onQuoteChange: (String) -> Unit = {},
    val onToggleQuote: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** Callbacks for trash, restore, and permanent deletion in the journal modal. */
class JournalTrashActions(
    val onTrash: (String) -> Unit = {},
    val onRestore: (String) -> Unit = {},
    val onRequestPurge: (String) -> Unit = {},
    val onDismissPurge: () -> Unit = {},
    val onConfirmPurge: () -> Unit = {},
    val onUndoShown: () -> Unit = {},
)

/** Callbacks for the reading journal block on the book page. */
class JournalActions(
    val onOpenAll: () -> Unit = {},
    val onWrite: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

/** Bundles the reading journal state and callbacks for [BookContent]. */
class BookJournalPart(
    val state: BookJournalUiState = BookJournalUiState(),
    val block: JournalActions = JournalActions(),
    val modal: BookJournalModalActions = BookJournalModalActions(),
    val editor: JournalEditorActions = JournalEditorActions(),
)

/**
 * Reading journal preview block shown on the book detail screen below `ReadingBlock`.
 * Hidden completely when the server does not support the journal or the page is offline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JournalBlock(
    state: BookJournalUiState,
    actions: JournalActions,
    modifier: Modifier = Modifier,
) {
    if (!state.supported) return
    val isExpanded = LocalWindowWidthClass.current == WindowWidthClass.Expanded
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(JournalBlockTag),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.section_journal),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (state.activeEntries.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = state.activeEntries.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.activeEntries.isNotEmpty() || state.trashedEntries.isNotEmpty()) {
                    TextButton(
                        onClick = actions.onOpenAll,
                        modifier = Modifier.testTag(JournalSeeAllButtonTag),
                    ) {
                        WrappingLabel(stringResource(R.string.journal_see_all))
                    }
                }
                if (state.activeEntries.isNotEmpty()) {
                    Button(
                        onClick = actions.onWrite,
                        modifier = Modifier.testTag(JournalWriteButtonTag),
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null)
                        Box(Modifier.width(6.dp))
                        WrappingLabel(stringResource(R.string.journal_write))
                    }
                }
            }
        }

        when {
            state.loadError && state.activeEntries.isEmpty() -> JournalLoadErrorCard(onRetry = actions.onRetry)
            state.activeEntries.isEmpty() && !state.loading -> JournalEmptyCard(onWrite = actions.onWrite)
            else -> JournalPreviewList(
                entries = state.activeEntries.take(PreviewCount),
                twoColumns = isExpanded && state.activeEntries.size >= PreviewCount,
                onClickEntry = actions.onOpenAll,
            )
        }
    }
}

@Composable
private fun JournalLoadErrorCard(onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.journal_error_load),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onRetry) {
                WrappingLabel(stringResource(R.string.journal_retry))
            }
        }
    }
}

@Composable
private fun JournalEmptyCard(onWrite: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.journal_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onWrite,
                modifier = Modifier.testTag(JournalWriteButtonTag),
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null)
                Box(Modifier.width(8.dp))
                WrappingLabel(stringResource(R.string.journal_write_first))
            }
        }
    }
}

@Composable
private fun JournalPreviewList(
    entries: List<BookJournalEntry>,
    twoColumns: Boolean,
    onClickEntry: () -> Unit,
) {
    if (twoColumns) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            entries.forEach { entry ->
                JournalEntryCard(
                    entry = entry,
                    preview = true,
                    onClick = onClickEntry,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            entries.forEach { entry ->
                JournalEntryCard(
                    entry = entry,
                    preview = true,
                    onClick = onClickEntry,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Shared card for previewing or reading a journal entry. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JournalEntryCard(
    entry: BookJournalEntry,
    preview: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val positionLabel = formatJournalPosition(entry.positionPercent, entry.positionSeconds)
    val dateLabel = if (entry.deletedAt != null) {
        stringResource(R.string.journal_deleted_on, formatJournalDate(entry.deletedAt!!))
    } else {
        formatJournalDate(entry.createdAt)
    }

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (positionLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = positionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (!entry.chapterTitle.isNullOrBlank()) {
                Text(
                    text = entry.chapterTitle!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = if (preview) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!entry.quote.isNullOrBlank()) {
                JournalQuoteBlock(
                    quote = entry.quote!!,
                    maxLines = if (preview) PreviewQuoteMaxLines else Int.MAX_VALUE,
                )
            }
            Text(
                text = entry.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (preview) PreviewBodyMaxLines else Int.MAX_VALUE,
                overflow = if (preview) TextOverflow.Ellipsis else TextOverflow.Clip,
            )
            footer?.invoke()
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(CardCorner),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(CardCorner),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            content = content,
        )
    }
}

@Composable
internal fun JournalQuoteBlock(quote: String, maxLines: Int = Int.MAX_VALUE) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(QuoteBarWidth)
                .fillMaxHeight()
                .background(QuoteBarColor, RoundedCornerShape(2.dp)),
        )
        Text(
            text = quote,
            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = if (maxLines < Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip,
        )
    }
}

@Composable
internal fun formatJournalPosition(percent: Double?, seconds: Double?): String? {
    if (percent != null) {
        return stringResource(R.string.journal_position_percent, percent.roundToInt())
    }
    if (seconds != null && seconds > 0.0) {
        val total = seconds.roundToInt()
        val hours = total / SecondsPerHour
        val minutes = (total % SecondsPerHour) / SecondsPerMinute
        return if (hours > 0) "${hours}h ${minutes.toString().padStart(2, '0')}" else "${minutes} min"
    }
    return null
}

internal fun formatJournalDate(instant: Instant, locale: Locale = Locale.getDefault()): String {
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return formatter.format(instant.atZone(ZoneId.systemDefault()).toLocalDate())
}
