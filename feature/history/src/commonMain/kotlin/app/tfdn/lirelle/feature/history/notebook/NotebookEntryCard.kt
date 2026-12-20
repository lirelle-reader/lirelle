package app.tfdn.lirelle.feature.history.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.NotebookBookLabel
import app.tfdn.lirelle.core.library.model.NotebookEntry
import app.tfdn.lirelle.feature.history.currentLocaleTag
import app.tfdn.lirelle.feature.history.formatOneDecimal
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.notebook_entry_kind_bookmark
import app.tfdn.lirelle.feature.history.resources.notebook_entry_kind_highlight
import app.tfdn.lirelle.feature.history.resources.notebook_entry_kind_journal
import app.tfdn.lirelle.feature.history.resources.notebook_entry_kind_review
import app.tfdn.lirelle.feature.history.resources.notebook_entry_percent
import app.tfdn.lirelle.feature.history.resources.notebook_entry_rating
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Renders one Notebook entry card (highlight, journal, bookmark, or review). */
@Composable
internal fun NotebookEntryCard(
    entry: NotebookEntry,
    book: NotebookBookLabel?,
    colorNames: Map<String, String>,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EntryHeader(entry, book, colorNames, onOpenBook)
            EntryBody(entry)
            EntryFooter(entry)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryHeader(
    entry: NotebookEntry,
    book: NotebookBookLabel?,
    colorNames: Map<String, String>,
    onOpenBook: (BookId) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenBook(entry.bookId) }
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (book != null) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                book.author?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            EntryKindBadge(entry, colorNames)
        }
    }
}

@Composable
private fun EntryKindBadge(entry: NotebookEntry, colorNames: Map<String, String>) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (entry) {
                is NotebookEntry.Highlight -> {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(entry.color)),
                    )
                    Text(
                        text = resolvedColorLabel(entry.color, colorNames),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    if (entry.starred) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                is NotebookEntry.Journal -> {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(Res.string.notebook_entry_kind_journal),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                is NotebookEntry.Bookmark -> {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(Res.string.notebook_entry_kind_bookmark),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                is NotebookEntry.Review -> {
                    val localeTag = currentLocaleTag()
                    val label = entry.rating?.let { r ->
                        stringResource(Res.string.notebook_entry_rating, formatOneDecimal(r.toDouble(), localeTag))
                    } ?: stringResource(Res.string.notebook_entry_kind_review)
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(text = label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun EntryBody(entry: NotebookEntry) {
    when (entry) {
        is NotebookEntry.Highlight -> {
            QuoteStripe(text = entry.text, stripeColor = parseHexColor(entry.color))
            entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(text = note, style = MaterialTheme.typography.bodyMedium)
            }
        }
        is NotebookEntry.Journal -> {
            entry.quote?.takeIf { it.isNotBlank() }?.let { quote ->
                QuoteStripe(text = quote, stripeColor = MaterialTheme.colorScheme.tertiary)
            }
            if (entry.body.isNotBlank()) {
                Text(text = entry.body, style = MaterialTheme.typography.bodyMedium)
            }
        }
        is NotebookEntry.Bookmark -> {
            if (entry.title.isNotBlank()) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
            entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is NotebookEntry.Review -> {
            if (entry.body.isNotBlank()) {
                Text(text = entry.body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun QuoteStripe(text: String, stripeColor: Color) {
    Row(modifier = Modifier.height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(stripeColor),
        )
        Text(
            text = text,
            modifier = Modifier.padding(start = 10.dp),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
            ),
        )
    }
}

@Composable
private fun EntryFooter(entry: NotebookEntry) {
    val leftLabel = when (entry) {
        is NotebookEntry.Highlight -> entry.chapterTitle?.takeIf { it.isNotBlank() }
            ?: stringResource(Res.string.notebook_entry_kind_highlight)
        is NotebookEntry.Journal -> entry.chapterTitle?.takeIf { it.isNotBlank() }
            ?: entry.positionPercent?.let { stringResource(Res.string.notebook_entry_percent, it.roundToInt()) }
            ?: stringResource(Res.string.notebook_entry_kind_journal)
        is NotebookEntry.Bookmark -> stringResource(Res.string.notebook_entry_kind_bookmark)
        is NotebookEntry.Review -> stringResource(Res.string.notebook_entry_kind_review)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = leftLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatNotebookDate(entry.createdAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
