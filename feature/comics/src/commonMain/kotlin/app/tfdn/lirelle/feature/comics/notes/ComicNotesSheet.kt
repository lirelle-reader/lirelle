package app.tfdn.lirelle.feature.comics.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.comics.layout.pageNumberOf
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.designsystem.WordsLabel
import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.core.reader.marks.MarkId
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.comics.rememberComicDayFormatter
import app.tfdn.lirelle.core.ui.sheetListHeight
import app.tfdn.lirelle.feature.comics.ComicNotesActions
import app.tfdn.lirelle.feature.comics.ComicReaderUiState
import app.tfdn.lirelle.feature.comics.MinTarget
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.delay
import app.tfdn.lirelle.feature.comics.resources.Res
import app.tfdn.lirelle.feature.comics.resources.comics_end_device_undo
import app.tfdn.lirelle.feature.comics.resources.comics_notes_add
import app.tfdn.lirelle.feature.comics.resources.comics_notes_add_page
import app.tfdn.lirelle.feature.comics.resources.comics_notes_add_pages
import app.tfdn.lirelle.feature.comics.resources.comics_notes_current_page
import app.tfdn.lirelle.feature.comics.resources.comics_notes_delete_description
import app.tfdn.lirelle.feature.comics.resources.comics_notes_deleted
import app.tfdn.lirelle.feature.comics.resources.comics_notes_edit_description
import app.tfdn.lirelle.feature.comics.resources.comics_notes_empty
import app.tfdn.lirelle.feature.comics.resources.comics_notes_empty_readonly
import app.tfdn.lirelle.feature.comics.resources.comics_notes_heading
import app.tfdn.lirelle.feature.comics.resources.comics_notes_heading_count
import app.tfdn.lirelle.feature.comics.resources.comics_page

const val ComicNotesSheetTag = "comic-notes-sheet"
const val ComicNotesAddButtonTag = "comic-notes-add"
const val ComicNotesUndoTag = "comic-notes-undo"

private const val UndoShownMillis = 4_000L
private val RowGutter = 20.dp
private val RowVerticalPadding = 12.dp
private val ColourBarWidth = 4.dp
private val BarGap = 12.dp
private val UndoMaxWidth = 560.dp

/**
 * The notes list of the comic reader, in a [GripSheet] matching the EPUB reader's marks sheet on both
 * tablet and phone. Lists page notes in page order, highlights those on the active spread, jumps to a
 * note's page on tap, and offers Add, Edit and Delete (with Undo).
 */
@Composable
internal fun ComicNotesSheet(
    state: ComicReaderUiState,
    actions: ComicNotesActions,
    now: Instant = remember { Clock.System.now() },
) {
    val formatDay = rememberComicDayFormatter()
    val currentPages = state.spread?.pages.orEmpty()
    val notes = state.notes
    GripSheet(onDismissRequest = actions::closeNotesSheet) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetListHeight())
                .testTag(ComicNotesSheetTag),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                NotesHeader(
                    count = notes.items.size,
                    canCreate = notes.canCreate,
                    currentPages = currentPages,
                    onAdd = actions::startNewNote,
                )
                HorizontalDivider()
                if (notes.items.isEmpty()) {
                    EmptyNotes(notes.canCreate)
                } else {
                    NotesList(
                        items = notes.items,
                        currentPages = currentPages,
                        dayOf = { formatDay(it, now) },
                        onJump = actions::jumpToNote,
                        onEdit = actions::startEditNote,
                        onDelete = actions::deleteNote,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            notes.undoDelete?.let { undoId ->
                NoteUndoBar(
                    undoId = undoId,
                    onUndo = actions::undoDeleteNote,
                    onDismiss = actions::dismissUndoNote,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotesHeader(
    count: Int,
    canCreate: Boolean,
    currentPages: List<Int>,
    onAdd: () -> Unit,
) {
    val heading = if (count > 0) {
        stringResource(Res.string.comics_notes_heading_count, count)
    } else {
        stringResource(Res.string.comics_notes_heading)
    }
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = RowGutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = heading,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        if (canCreate) {
            val addLabel = addNoteLabel(currentPages)
            FilledTonalButton(
                onClick = onAdd,
                modifier = Modifier.testTag(ComicNotesAddButtonTag),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                WordsLabel(addLabel)
            }
        }
    }
}

@Composable
private fun addNoteLabel(currentPages: List<Int>): String = when (currentPages.size) {
    0 -> stringResource(Res.string.comics_notes_add)
    1 -> stringResource(Res.string.comics_notes_add_page, pageNumberOf(currentPages[0]))
    else -> stringResource(
        Res.string.comics_notes_add_pages,
        pageNumberOf(currentPages.first()),
        pageNumberOf(currentPages.last()),
    )
}

@Composable
private fun NotesList(
    items: List<ComicPageNote>,
    currentPages: List<Int>,
    dayOf: (Instant) -> String,
    onJump: (Int) -> Unit,
    onEdit: (MarkId) -> Unit,
    onDelete: (MarkId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstCurrent = currentPages.firstOrNull()
    val initialIndex = remember(items.size, firstCurrent) {
        if (firstCurrent == null) 0 else items.indexOfFirst { it.page >= firstCurrent }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val pageSet = remember(currentPages) { currentPages.toSet() }
    LazyColumn(modifier = modifier.fillMaxWidth(), state = listState) {
        items(items, key = { it.id.value }) { note ->
            ComicNoteRow(
                note = note,
                isCurrent = note.page in pageSet,
                day = dayOf(note.createdAt),
                onJump = { onJump(note.page) },
                onEdit = { onEdit(note.id) },
                onDelete = { onDelete(note.id) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComicNoteRow(
    note: ComicPageNote,
    isCurrent: Boolean,
    day: String,
    onJump: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val pageNum = pageNumberOf(note.page)
    val colour = parseNoteColour(note.color)
    val highlightBg = if (isCurrent) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
    } else {
        Color.Transparent
    }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(highlightBg)
                .clickable(onClick = onJump)
                .drawBehind { drawColourBar(colour) }
                .heightIn(min = 56.dp)
                .padding(start = RowGutter + ColourBarWidth + BarGap, end = 8.dp)
                .padding(vertical = RowVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.comics_page, pageNum),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (isCurrent) {
                        Text(
                            text = stringResource(Res.string.comics_notes_current_page),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(text = note.note, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = day,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(MinTarget).testTag("comic-note-edit-${note.id.value}"),
            ) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = stringResource(Res.string.comics_notes_edit_description, pageNum),
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(MinTarget).testTag("comic-note-delete-${note.id.value}"),
            ) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = stringResource(Res.string.comics_notes_delete_description, pageNum),
                )
            }
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = RowGutter))
    }
}

@Composable
private fun EmptyNotes(canCreate: Boolean) {
    Text(
        text = stringResource(
            if (canCreate) Res.string.comics_notes_empty else Res.string.comics_notes_empty_readonly,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun NoteUndoBar(
    undoId: MarkId,
    onUndo: () -> Unit,
    onDismiss: (MarkId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityManager.current
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(undoId) {
        val timeout = accessibility?.calculateRecommendedTimeoutMillis(
            UndoShownMillis,
            containsIcons = false,
            containsText = true,
            containsControls = true,
        ) ?: UndoShownMillis
        delay(timeout)
        dismiss(undoId)
    }
    Surface(
        modifier = modifier
            .testTag(ComicNotesUndoTag)
            .padding(horizontal = 12.dp)
            .widthIn(max = UndoMaxWidth)
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.comics_notes_deleted),
                modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(
                onClick = onUndo,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
            ) {
                SingleLineLabel(stringResource(Res.string.comics_end_device_undo))
            }
        }
    }
}

private fun DrawScope.drawColourBar(colour: Color) {
    val width = ColourBarWidth.toPx()
    val inset = RowGutter.toPx()
    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - inset - width else inset
    val top = RowVerticalPadding.toPx()
    drawRoundRect(
        color = colour,
        topLeft = Offset(left, top),
        size = Size(width, (size.height - 2 * top).coerceAtLeast(0f)),
        cornerRadius = CornerRadius(width / 2),
    )
}

internal fun parseNoteColour(stored: String): Color {
    val hex = HighlightColour.display(stored).removePrefix("#")
    val value = hex.toLongOrNull(HexRadix) ?: DefaultNoteColour
    val argb = if (hex.length <= HexRgbLength) value or OpaqueAlphaMask else value
    return Color(argb)
}

private const val HexRadix = 16
private const val HexRgbLength = 6
private const val OpaqueAlphaMask = 0xFF000000L
private const val DefaultNoteColour = 0xFFFFD54FL
