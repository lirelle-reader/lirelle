package app.tfdn.lirelle.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.designsystem.WordsLabel
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.history.model.ReadRecord
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.ui.BookCover
import app.tfdn.lirelle.core.ui.CawpileChip
import app.tfdn.lirelle.core.ui.CawpileModal
import app.tfdn.lirelle.core.ui.StarRatingInput
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.resources.cawpile_removed_snackbar
import app.tfdn.lirelle.core.ui.resources.cawpile_undo
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.history_back
import app.tfdn.lirelle.feature.history.resources.read_detail_open_book
import app.tfdn.lirelle.feature.history.resources.read_detail_rate_error
import app.tfdn.lirelle.feature.history.resources.read_detail_remove_cancel
import app.tfdn.lirelle.feature.history.resources.read_detail_remove_confirm_action
import app.tfdn.lirelle.feature.history.resources.read_detail_remove_confirm_body
import app.tfdn.lirelle.feature.history.resources.read_detail_remove_confirm_title
import app.tfdn.lirelle.feature.history.resources.read_detail_remove_error
import app.tfdn.lirelle.feature.history.resources.read_detail_remove_from_history
import app.tfdn.lirelle.feature.history.resources.read_detail_removed
import app.tfdn.lirelle.feature.history.resources.read_detail_title
import app.tfdn.lirelle.feature.history.resources.read_detail_untitled
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.stringResource

private val ContentMaxWidth = 600.dp
private val CoverWidth = 96.dp
private const val StackedFontScale = 1.5f

/** Callbacks for permanently removing a deleted book's entry from reading history. */
data class ReadDetailRemovalActions(
    val onRequest: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** Callbacks for viewing, editing, matching, or removing a read's optional CAWPILE rating. */
data class ReadDetailCawpileActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onSave: (CawpileVariant, CawpileScores) -> Unit = { _, _ -> },
    val onRemove: () -> Unit = {},
    val onMatch: () -> Unit = {},
    val onUndoRemove: () -> Unit = {},
    val onUndoShown: () -> Unit = {},
)

@Composable
fun ReadDetailRoute(
    readId: ReadId,
    bookId: BookId?,
    onOpenBook: (bookId: BookId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = remember(readId, bookId) {
        MutableCreationExtras().apply {
            this[ReadDetailSavedStateKey] = SavedStateHandle(
                buildMap {
                    put("readId", readId.value)
                    if (bookId != null) put("bookId", bookId.value)
                },
            )
        }
    }
    val viewModel: ReadDetailViewModel = viewModel(
        factory = LocalMetroViewModelFactory.current,
        key = "read-detail-${readId.value}",
        extras = extras,
    )
    ReadDetailRoute(
        onOpenBook = onOpenBook,
        onBack = onBack,
        viewModel = viewModel,
        modifier = modifier,
    )
}

@Composable
fun ReadDetailRoute(
    onOpenBook: (bookId: BookId) -> Unit,
    onBack: () -> Unit,
    viewModel: ReadDetailViewModel = metroViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.removedFromHistory) {
        if (state.removedFromHistory) onBack()
    }
    ReadDetailScreen(
        state = state,
        onSetRating = viewModel::setRating,
        onOpenBook = onOpenBook,
        onBack = onBack,
        onRetryMarks = viewModel::retryMarks,
        modifier = modifier,
        removal = ReadDetailRemovalActions(
            onRequest = viewModel::requestRemove,
            onConfirm = viewModel::confirmRemove,
            onDismiss = viewModel::dismissRemove,
        ),
        cawpile = ReadDetailCawpileActions(
            onOpen = viewModel::openCawpile,
            onClose = viewModel::closeCawpile,
            onSave = viewModel::saveCawpile,
            onRemove = viewModel::removeCawpile,
            onMatch = viewModel::matchCawpile,
            onUndoRemove = viewModel::undoRemoveCawpile,
            onUndoShown = viewModel::onRemovedCawpileUndoShown,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadDetailScreen(
    state: ReadDetailUiState,
    onSetRating: (Float?) -> Unit,
    onOpenBook: (bookId: BookId) -> Unit,
    onBack: () -> Unit,
    onRetryMarks: () -> Unit,
    modifier: Modifier = Modifier,
    removal: ReadDetailRemovalActions = ReadDetailRemovalActions(),
    cawpile: ReadDetailCawpileActions = ReadDetailCawpileActions(),
) {
    val snackbars = remember { SnackbarHostState() }
    val cawpileRemovedText = stringResource(UiRes.string.cawpile_removed_snackbar)
    val cawpileUndoText = stringResource(UiRes.string.cawpile_undo)
    val removedForUndo = (state.cawpile as? CawpileUi.Available)?.removedForUndo
    LaunchedEffect(removedForUndo) {
        if (removedForUndo != null) {
            val result = snackbars.showSnackbar(
                message = cawpileRemovedText,
                actionLabel = cawpileUndoText,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                cawpile.onUndoRemove()
            } else {
                cawpile.onUndoShown()
            }
        }
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbars) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.read_detail_title),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.history_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = ContentMaxWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                BookHeader(state.record)
                (state.rating as? RatingUi.Editable)?.let {
                    RatingRow(
                        rating = it,
                        cawpile = state.cawpile as? CawpileUi.Available,
                        onSetRating = onSetRating,
                        onOpenCawpile = cawpile.onOpen,
                    )
                }
                state.record?.let { MetadataGrid(it, state.capabilities) }
                MarksSections(state.marks, onRetryMarks)
                state.openBookId?.let { bookId ->
                    Button(onClick = { onOpenBook(bookId) }, modifier = Modifier.fillMaxWidth()) {
                        WrappingLabel(stringResource(Res.string.read_detail_open_book))
                    }
                }
                (state.removal as? RemovalUi.Available)?.let { removalUi ->
                    RemoveFromHistorySection(removalUi, removal.onRequest)
                }
            }
        }
    }
    if ((state.removal as? RemovalUi.Available)?.confirming == true) {
        RemoveFromHistoryDialog(onConfirm = removal.onConfirm, onDismiss = removal.onDismiss)
    }
    val cawpileUi = state.cawpile as? CawpileUi.Available
    if (cawpileUi?.sheetOpen == true) {
        CawpileModal(
            bookTitle = state.record?.title.orEmpty(),
            saved = cawpileUi.rating,
            currentStars = (state.rating as? RatingUi.Editable)?.stars,
            halfStars = cawpileUi.halfStars,
            saving = cawpileUi.saving,
            error = cawpileUi.error,
            onSave = cawpile.onSave,
            onRemove = cawpile.onRemove,
            onMatch = cawpile.onMatch,
            onDismiss = cawpile.onClose,
        )
    }
}

@Composable
private fun RemoveFromHistorySection(removal: RemovalUi.Available, onRequest: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onClick = onRequest,
            enabled = !removal.removing,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        ) {
            WordsLabel(stringResource(Res.string.read_detail_remove_from_history))
        }
        if (removal.error) {
            Text(
                text = stringResource(Res.string.read_detail_remove_error),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun RemoveFromHistoryDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.read_detail_remove_confirm_title)) },
        text = { Text(stringResource(Res.string.read_detail_remove_confirm_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                SingleLineLabel(stringResource(Res.string.read_detail_remove_confirm_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                SingleLineLabel(stringResource(Res.string.read_detail_remove_cancel))
            }
        },
    )
}

@Composable
private fun BookHeader(record: ReadRecord?) {
    // At a large text size the title would not fit beside the cover: it goes below it.
    val stacked = LocalDensity.current.fontScale >= StackedFontScale
    val cover = @Composable {
        BookCover(
            url = record?.detailCoverUrl,
            title = record?.title.orEmpty(),
            shape = CoverShape.Portrait,
            modifier = Modifier.width(CoverWidth),
            showTitleWhenMissing = false,
        )
    }
    val details = @Composable { modifier: Modifier -> BookDetails(record, modifier) }
    if (stacked) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            cover()
            details(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            cover()
            details(Modifier.weight(1f))
        }
    }
}

@Composable
private fun BookDetails(record: ReadRecord?, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = record?.title ?: stringResource(Res.string.read_detail_untitled),
            style = MaterialTheme.typography.titleLarge,
        )
        record?.authors?.takeIf { it.isNotEmpty() }?.let {
            Text(
                text = it.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        record?.let {
            Text(
                text = outcomeLabel(it.outcome),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (record?.removed == true) {
            Text(
                text = stringResource(Res.string.read_detail_removed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RatingRow(
    rating: RatingUi.Editable,
    cawpile: CawpileUi.Available?,
    onSetRating: (Float?) -> Unit,
    onOpenCawpile: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StarRatingInput(
            rating = rating.stars,
            halfStars = rating.halfStars,
            enabled = !rating.saving,
            onRate = onSetRating,
        )
        if (cawpile != null) {
            CawpileChip(
                cawpile = cawpile.rating,
                currentStars = rating.stars,
                halfStars = cawpile.halfStars,
                onClick = onOpenCawpile,
                compactEmptyLabel = false,
                enabled = !rating.saving && !cawpile.saving,
            )
        }
        if (rating.error) {
            Text(
                text = stringResource(Res.string.read_detail_rate_error),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
