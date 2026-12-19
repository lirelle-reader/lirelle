package app.tfdn.lirelle.feature.book.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import app.tfdn.lirelle.core.library.model.BookJournalStatus
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.resources.journal_cancel
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.journal_close
import app.tfdn.lirelle.feature.book.resources.journal_edit
import app.tfdn.lirelle.feature.book.resources.journal_empty_active
import app.tfdn.lirelle.feature.book.resources.journal_empty_trash
import app.tfdn.lirelle.feature.book.resources.journal_error_action
import app.tfdn.lirelle.feature.book.resources.journal_error_load
import app.tfdn.lirelle.feature.book.resources.journal_filter_active
import app.tfdn.lirelle.feature.book.resources.journal_filter_trash
import app.tfdn.lirelle.feature.book.resources.journal_new_entry
import app.tfdn.lirelle.feature.book.resources.journal_purge
import app.tfdn.lirelle.feature.book.resources.journal_purge_message
import app.tfdn.lirelle.feature.book.resources.journal_purge_title
import app.tfdn.lirelle.feature.book.resources.journal_restore
import app.tfdn.lirelle.feature.book.resources.journal_retry
import app.tfdn.lirelle.feature.book.resources.journal_trash
import app.tfdn.lirelle.feature.book.resources.journal_trashed_snackbar
import app.tfdn.lirelle.feature.book.resources.journal_undo
import app.tfdn.lirelle.feature.book.resources.section_journal
import org.jetbrains.compose.resources.stringResource

internal const val BookJournalModalTag = "book-journal-modal"
internal const val JournalFilterActiveTag = "book-journal-filter-active"
internal const val JournalFilterTrashTag = "book-journal-filter-trash"

private val TabletModalMaxWidth = 720.dp
private val TabletModalMaxHeight = 680.dp
private val ModalCorner = 28.dp

/** Callbacks for the full reading journal sheet/dialog. */
class BookJournalModalActions(
    val onClose: () -> Unit = {},
    val onSelectFilter: (BookJournalStatus) -> Unit = {},
    val onWrite: () -> Unit = {},
    val onEdit: (BookJournalEntry) -> Unit = {},
    val onRetry: () -> Unit = {},
    val trash: JournalTrashActions = JournalTrashActions(),
)

/**
 * Full reading journal modal for a book: bottom sheet on phones/medium widths, wide centered dialog on
 * tablet landscape. Supports Active / Trash tabs, editing, trashing with Undo, restoring, and purging.
 */
@Composable
internal fun BookJournalModal(
    bookTitle: String,
    state: BookJournalUiState,
    actions: BookJournalModalActions,
) {
    val snackbar = remember { SnackbarHostState() }
    val trashedText = stringResource(Res.string.journal_trashed_snackbar)
    val undoText = stringResource(Res.string.journal_undo)

    LaunchedEffect(state.undoTrashedClientId) {
        val clientId = state.undoTrashedClientId ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = trashedText,
            actionLabel = undoText,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) {
            actions.trash.onRestore(clientId)
        } else {
            actions.trash.onUndoShown()
        }
    }

    if (LocalWindowWidthClass.current == WindowWidthClass.Expanded) {
        Dialog(
            onDismissRequest = actions.onClose,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = TabletModalMaxWidth)
                    .heightIn(max = TabletModalMaxHeight)
                    .fillMaxWidth()
                    .testTag(BookJournalModalTag),
                shape = RoundedCornerShape(ModalCorner),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                BookJournalModalBody(
                    bookTitle = bookTitle,
                    state = state,
                    snackbar = snackbar,
                    actions = actions,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    } else {
        GripSheet(
            onDismissRequest = actions.onClose,
            modifier = Modifier.testTag(BookJournalModalTag),
        ) {
            BookJournalModalBody(
                bookTitle = bookTitle,
                state = state,
                snackbar = snackbar,
                actions = actions,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }

    if (state.pendingPurgeClientId != null) {
        AlertDialog(
            onDismissRequest = actions.trash.onDismissPurge,
            title = { Text(stringResource(Res.string.journal_purge_title)) },
            text = { Text(stringResource(Res.string.journal_purge_message)) },
            confirmButton = {
                TextButton(
                    onClick = actions.trash.onConfirmPurge,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    WrappingLabel(stringResource(Res.string.journal_purge))
                }
            },
            dismissButton = {
                TextButton(onClick = actions.trash.onDismissPurge) {
                    WrappingLabel(stringResource(UiRes.string.journal_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookJournalModalBody(
    bookTitle: String,
    state: BookJournalUiState,
    snackbar: SnackbarHostState,
    actions: BookJournalModalActions,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = stringResource(Res.string.section_journal),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = bookTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(onClick = actions.onWrite) {
                    Icon(Icons.Outlined.Edit, contentDescription = null)
                    Box(Modifier.width(6.dp))
                    WrappingLabel(stringResource(Res.string.journal_new_entry))
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = state.filter == BookJournalStatus.Active,
                    onClick = { actions.onSelectFilter(BookJournalStatus.Active) },
                    label = {
                        WrappingLabel(stringResource(Res.string.journal_filter_active, state.activeEntries.size))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    modifier = Modifier.testTag(JournalFilterActiveTag),
                )
                FilterChip(
                    selected = state.filter == BookJournalStatus.Trashed,
                    onClick = { actions.onSelectFilter(BookJournalStatus.Trashed) },
                    label = {
                        WrappingLabel(stringResource(Res.string.journal_filter_trash, state.trashedEntries.size))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    modifier = Modifier.testTag(JournalFilterTrashTag),
                )
            }

            if (state.actionError) {
                Text(
                    text = stringResource(Res.string.journal_error_action),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            val shown = if (state.filter == BookJournalStatus.Active) state.activeEntries else state.trashedEntries
            val showTrashError = state.filter == BookJournalStatus.Trashed && state.trashLoadError && shown.isEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (showTrashError) {
                    Column(
                        modifier = Modifier.padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.journal_error_load),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        OutlinedButton(onClick = actions.onRetry) {
                            WrappingLabel(stringResource(Res.string.journal_retry))
                        }
                    }
                } else if (shown.isEmpty()) {
                    Text(
                        text = stringResource(
                            if (state.filter == BookJournalStatus.Active) {
                                Res.string.journal_empty_active
                            } else {
                                Res.string.journal_empty_trash
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    shown.forEach { entry ->
                        val busy = entry.clientId in state.busyClientIds
                        JournalEntryCard(
                            entry = entry,
                            preview = false,
                            modifier = Modifier.fillMaxWidth(),
                            footer = {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (state.filter == BookJournalStatus.Active) {
                                        TextButton(onClick = { actions.onEdit(entry) }, enabled = !busy) {
                                            WrappingLabel(stringResource(Res.string.journal_edit))
                                        }
                                        TextButton(
                                            onClick = { actions.trash.onTrash(entry.clientId) },
                                            enabled = !busy,
                                            colors = ButtonDefaults.textButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error,
                                            ),
                                        ) {
                                            WrappingLabel(stringResource(Res.string.journal_trash))
                                        }
                                    } else {
                                        TextButton(
                                            onClick = { actions.trash.onRestore(entry.clientId) },
                                            enabled = !busy,
                                        ) {
                                            WrappingLabel(stringResource(Res.string.journal_restore))
                                        }
                                        TextButton(
                                            onClick = { actions.trash.onRequestPurge(entry.clientId) },
                                            enabled = !busy,
                                            colors = ButtonDefaults.textButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error,
                                            ),
                                        ) {
                                            WrappingLabel(stringResource(Res.string.journal_purge))
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = actions.onClose) {
                    WrappingLabel(stringResource(Res.string.journal_close))
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
