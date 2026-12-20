package app.tfdn.lirelle.feature.comics.notes

import org.jetbrains.compose.resources.StringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import app.tfdn.lirelle.feature.comics.formatComicInt
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.comics.layout.pageNumberOf
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.designsystem.WordsLabel
import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.feature.comics.ComicNotesActions
import app.tfdn.lirelle.feature.comics.MinTarget
import app.tfdn.lirelle.feature.comics.resources.Res
import app.tfdn.lirelle.feature.comics.resources.comics_end_device_delete
import app.tfdn.lirelle.feature.comics.resources.comics_note_cancel
import app.tfdn.lirelle.feature.comics.resources.comics_note_color_blue
import app.tfdn.lirelle.feature.comics.resources.comics_note_color_custom
import app.tfdn.lirelle.feature.comics.resources.comics_note_color_green
import app.tfdn.lirelle.feature.comics.resources.comics_note_color_pink
import app.tfdn.lirelle.feature.comics.resources.comics_note_color_yellow
import app.tfdn.lirelle.feature.comics.resources.comics_note_count
import app.tfdn.lirelle.feature.comics.resources.comics_note_discard
import app.tfdn.lirelle.feature.comics.resources.comics_note_discard_title
import app.tfdn.lirelle.feature.comics.resources.comics_note_edit_title
import app.tfdn.lirelle.feature.comics.resources.comics_note_field_label
import app.tfdn.lirelle.feature.comics.resources.comics_note_keep_editing
import app.tfdn.lirelle.feature.comics.resources.comics_note_new_title
import app.tfdn.lirelle.feature.comics.resources.comics_note_page_label
import app.tfdn.lirelle.feature.comics.resources.comics_note_save
import app.tfdn.lirelle.feature.comics.resources.comics_page

const val ComicNoteEditorTag = "comic-note-editor"
const val ComicNoteFieldTag = "comic-note-field"
const val ComicNoteSaveTag = "comic-note-save"

private const val NoteCountFrom = 3_500
private const val NoteMinLines = 3
private const val NoteMaxLines = 6
private const val MaxSheetFraction = 0.85f
private val PanelMaxWidth = 640.dp
private val PanelCorner = 24.dp
private val Gutter = 16.dp
private val DotSize = 26.dp
private val RingWidth = 2.dp
private val EdgeWidth = 1.dp
private val RingGap = 2.dp

/**
 * Add or edit a page-level note, matching the EPUB reader's `HighlightPanel` layout and keyboard handling.
 * When adding on a two-page spread, offers a segmented page picker so the user picks the target page.
 */
@Composable
internal fun ComicNoteEditorSheet(
    editor: ComicNoteEditorUi,
    actions: ComicNotesActions,
    modifier: Modifier = Modifier,
) {
    val noteState = rememberNoteTextState(editor, actions)
    val pane = stringResource(
        if (editor.isEdit) Res.string.comics_note_edit_title else Res.string.comics_note_new_title,
    )
    BoxWithConstraints(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .pointerInput(actions) { detectTapGestures { actions.closeNoteEditor() } },
        )
        Surface(
            modifier = Modifier
                .testTag(ComicNoteEditorTag)
                .semantics { paneTitle = pane }
                .widthIn(max = PanelMaxWidth)
                .fillMaxWidth()
                .heightIn(max = maxHeight * MaxSheetFraction),
            shape = RoundedCornerShape(topStart = PanelCorner, topEnd = PanelCorner),
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = Gutter, end = Gutter, top = 10.dp, bottom = Gutter),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                EditorHandle(Modifier.align(Alignment.CenterHorizontally))
                EditorTitle(editor)
                if (!editor.isEdit && editor.spreadPages.size == 2) {
                    SpreadPagePicker(editor.spreadPages, editor.page, actions::selectNotePage)
                }
                NoteColourDots(editor.color, editor.initialColor, actions::setNoteColour)
                NoteTextField(noteState, editor)
                EditorButtons(editor, actions)
            }
        }
    }
    if (editor.confirmDiscard) DiscardNoteDialog(actions)
}

@Composable
private fun EditorHandle(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 36.dp, height = 4.dp)
            .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorTitle(editor: ComicNoteEditorUi) {
    val title = stringResource(
        if (editor.isEdit) Res.string.comics_note_edit_title else Res.string.comics_note_new_title,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        if (editor.isEdit || editor.spreadPages.size <= 1) {
            Text(
                text = stringResource(Res.string.comics_page, pageNumberOf(editor.page)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SpreadPagePicker(pages: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(Res.string.comics_note_page_label),
            style = MaterialTheme.typography.labelLarge,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            pages.forEachIndexed { index, page ->
                SegmentedButton(
                    selected = page == selected,
                    onClick = { onPick(page) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = pages.size),
                    modifier = Modifier.testTag("comic-note-page-$page"),
                ) {
                    WordsLabel(stringResource(Res.string.comics_page, pageNumberOf(page)))
                }
            }
        }
    }
}

@Composable
private fun NoteColourDots(current: String, initial: String, onPick: (String) -> Unit) {
    val customHex = initial.takeUnless { hex -> HighlightColour.entries.any { it.hex.equals(hex, ignoreCase = true) } }
    Row(Modifier.selectableGroup()) {
        if (customHex != null) {
            ColourDot(
                hex = customHex,
                spoken = stringResource(Res.string.comics_note_color_custom),
                selected = current.equals(customHex, ignoreCase = true),
                onPick = { onPick(customHex) },
            )
        }
        HighlightColour.entries.forEach { colour ->
            ColourDot(
                hex = colour.hex,
                spoken = stringResource(colour.spoken),
                selected = current.equals(colour.hex, ignoreCase = true),
                onPick = { onPick(colour.hex) },
            )
        }
    }
}

@Composable
private fun ColourDot(hex: String, spoken: String, selected: Boolean, onPick: () -> Unit) {
    val ring = if (selected) Modifier.border(RingWidth, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier
    val edge = if (selected) {
        Modifier
    } else {
        Modifier.border(EdgeWidth, MaterialTheme.colorScheme.outlineVariant, CircleShape)
    }
    Box(
        modifier = Modifier
            .size(MinTarget)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onPick)
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(DotSize + (RingWidth + RingGap) * 2)
                .then(ring)
                .padding(RingWidth + RingGap)
                .background(parseNoteColour(hex), CircleShape)
                .then(edge),
        )
    }
}

@Composable
private fun rememberNoteTextState(editor: ComicNoteEditorUi, actions: ComicNotesActions): TextFieldState {
    val key = editor.editId?.value ?: "new"
    val state = rememberSaveable(key, saver = TextFieldState.Saver) { TextFieldState(editor.draft) }
    val draft by rememberUpdatedState(editor.draft)
    val callbacks by rememberUpdatedState(actions)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { if (it != draft) callbacks.editNoteText(it) }
    }
    return state
}

@Composable
private fun NoteTextField(note: TextFieldState, editor: ComicNoteEditorUi) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(editor.editId) { focus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(Res.string.comics_note_field_label),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
        )
        val length = note.text.length
        OutlinedTextField(
            state = note,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .testTag(ComicNoteFieldTag),
            inputTransformation = InputTransformation.maxLengthTrim(ComicNoteMaxLength),
            lineLimits = TextFieldLineLimits.MultiLine(NoteMinLines, NoteMaxLines),
            supportingText = if (length >= NoteCountFrom) {
                {
                    Text(
                        stringResource(
                            Res.string.comics_note_count,
                            formatComicInt(length),
                            formatComicInt(ComicNoteMaxLength),
                        ),
                    )
                }
            } else {
                null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorButtons(editor: ComicNoteEditorUi, actions: ComicNotesActions) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.Center,
    ) {
        FlowRow {
            editor.editId?.let { editId ->
                TextButton(
                    onClick = {
                        focus.clearFocus()
                        keyboard?.hide()
                        actions.deleteNote(editId)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    SingleLineLabel(stringResource(Res.string.comics_end_device_delete))
                }
            }
            TextButton(
                onClick = {
                    focus.clearFocus()
                    keyboard?.hide()
                    actions.closeNoteEditor()
                },
            ) {
                SingleLineLabel(stringResource(Res.string.comics_note_cancel))
            }
        }
        Button(
            onClick = {
                focus.clearFocus()
                keyboard?.hide()
                actions.saveNote()
            },
            enabled = editor.canSave,
            modifier = Modifier.testTag(ComicNoteSaveTag),
        ) {
            SingleLineLabel(stringResource(Res.string.comics_note_save))
        }
    }
}

@Composable
private fun DiscardNoteDialog(actions: ComicNotesActions) {
    AlertDialog(
        onDismissRequest = actions::keepEditingNote,
        title = { Text(stringResource(Res.string.comics_note_discard_title)) },
        confirmButton = {
            TextButton(onClick = actions::discardNoteEditor) {
                SingleLineLabel(stringResource(Res.string.comics_note_discard))
            }
        },
        dismissButton = {
            TextButton(onClick = actions::keepEditingNote) {
                SingleLineLabel(stringResource(Res.string.comics_note_keep_editing))
            }
        },
    )
}

private val HighlightColour.spoken: StringResource
    get() = when (this) {
        HighlightColour.Yellow -> Res.string.comics_note_color_yellow
        HighlightColour.Green -> Res.string.comics_note_color_green
        HighlightColour.Blue -> Res.string.comics_note_color_blue
        HighlightColour.Pink -> Res.string.comics_note_color_pink
    }
