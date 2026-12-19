package app.tfdn.lirelle.core.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.journal_body_label
import app.tfdn.lirelle.core.ui.resources.journal_body_placeholder
import app.tfdn.lirelle.core.ui.resources.journal_cancel
import app.tfdn.lirelle.core.ui.resources.journal_captured_chapter_position
import app.tfdn.lirelle.core.ui.resources.journal_captured_position
import app.tfdn.lirelle.core.ui.resources.journal_editor_edit_title
import app.tfdn.lirelle.core.ui.resources.journal_editor_new_title
import app.tfdn.lirelle.core.ui.resources.journal_error_save
import app.tfdn.lirelle.core.ui.resources.journal_quote_label
import app.tfdn.lirelle.core.ui.resources.journal_quote_placeholder
import app.tfdn.lirelle.core.ui.resources.journal_quote_toggle
import app.tfdn.lirelle.core.ui.resources.journal_save

const val JournalEditorModalTag = "book-journal-editor"
const val JournalBodyInputTag = "book-journal-body-input"
const val JournalQuoteToggleTag = "book-journal-quote-toggle"
const val JournalQuoteInputTag = "book-journal-quote-input"
const val JournalSaveButtonTag = "book-journal-save"

private val EditorDialogMaxWidth = 520.dp
private val EditorCorner = 28.dp
private const val BodyMinLines = 4
private const val BodyMaxLines = 8
private const val QuoteMinLines = 2
private const val QuoteMaxLines = 5

/**
 * Shared create or edit modal for a single reading journal entry: bottom sheet on compact/medium
 * windows, centered dialog on expanded tablet windows.
 */
@Composable
fun JournalEditorModal(
    state: JournalEditorState,
    onBodyChange: (String) -> Unit,
    onQuoteChange: (String) -> Unit,
    onToggleQuote: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    preferTimePosition: Boolean = false,
) {
    if (LocalWindowWidthClass.current == WindowWidthClass.Expanded) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = EditorDialogMaxWidth)
                    .fillMaxWidth()
                    .testTag(JournalEditorModalTag),
                shape = RoundedCornerShape(EditorCorner),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                JournalEditorContent(
                    state = state,
                    preferTimePosition = preferTimePosition,
                    onBodyChange = onBodyChange,
                    onQuoteChange = onQuoteChange,
                    onToggleQuote = onToggleQuote,
                    onSave = onSave,
                    onDismiss = onDismiss,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    } else {
        GripSheet(
            onDismissRequest = onDismiss,
            modifier = Modifier.testTag(JournalEditorModalTag),
        ) {
            JournalEditorContent(
                state = state,
                preferTimePosition = preferTimePosition,
                onBodyChange = onBodyChange,
                onQuoteChange = onQuoteChange,
                onToggleQuote = onToggleQuote,
                onSave = onSave,
                onDismiss = onDismiss,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JournalEditorContent(
    state: JournalEditorState,
    preferTimePosition: Boolean,
    onBodyChange: (String) -> Unit,
    onQuoteChange: (String) -> Unit,
    onToggleQuote: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionText = formatJournalPosition(
        percent = state.capturedPercent,
        seconds = state.capturedSeconds,
        preferTime = preferTimePosition,
    )
    val chapter = state.capturedChapter?.trim()?.takeIf { it.isNotEmpty() }
    val contextPill = when {
        chapter != null && positionText != null ->
            stringResource(Res.string.journal_captured_chapter_position, chapter, positionText)
        chapter != null -> chapter
        positionText != null -> stringResource(Res.string.journal_captured_position, positionText)
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    if (state.isEditing) Res.string.journal_editor_edit_title else Res.string.journal_editor_new_title,
                ),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (contextPill != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = contextPill,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        OutlinedTextField(
            value = state.body,
            onValueChange = onBodyChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(JournalBodyInputTag),
            label = { Text(stringResource(Res.string.journal_body_label)) },
            placeholder = { Text(stringResource(Res.string.journal_body_placeholder)) },
            enabled = !state.saving,
            minLines = BodyMinLines,
            maxLines = BodyMaxLines,
        )

        TextButton(
            onClick = onToggleQuote,
            enabled = !state.saving,
            modifier = Modifier.testTag(JournalQuoteToggleTag),
        ) {
            WrappingLabel(stringResource(Res.string.journal_quote_toggle))
        }

        if (state.quoteExpanded) {
            OutlinedTextField(
                value = state.quote,
                onValueChange = onQuoteChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(JournalQuoteInputTag),
                label = { Text(stringResource(Res.string.journal_quote_label)) },
                placeholder = { Text(stringResource(Res.string.journal_quote_placeholder)) },
                enabled = !state.saving,
                minLines = QuoteMinLines,
                maxLines = QuoteMaxLines,
            )
        }

        if (state.error) {
            Text(
                text = stringResource(Res.string.journal_error_save),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = onDismiss, enabled = !state.saving) {
                WrappingLabel(stringResource(Res.string.journal_cancel))
            }
            Button(
                onClick = onSave,
                enabled = state.canSave,
                modifier = Modifier.testTag(JournalSaveButtonTag),
            ) {
                WrappingLabel(stringResource(Res.string.journal_save))
            }
        }
    }
}
