package app.tfdn.lirelle.feature.comics

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.ui.journal.JournalEditorModal
import app.tfdn.lirelle.core.ui.journal.JournalEditorState
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.resources.journal_saved_snackbar

/** Actions for creating a BookOrbit reading journal entry from the comics / PDF reader. */
interface ComicJournalActions {
    fun openJournal() = Unit

    fun updateJournalBody(text: String) = Unit

    fun updateJournalQuote(text: String) = Unit

    fun toggleJournalQuote() = Unit

    fun saveJournal() = Unit

    fun closeJournal() = Unit

    fun journalSavedShown() = Unit
}

/** Manages quick reading journal entry creation from the CBZ/images/PDF reader. */
internal class ComicJournalPart(
    private val core: ComicCore,
    private val repository: BookJournalRepository,
    private val online: Flow<Boolean>,
    private val changes: ReadingChanges,
) : ComicJournalActions {

    private var lastOnline = false

    fun start() {
        core.scope.launch {
            online.collect { connected ->
                lastOnline = connected
                val available = connected && repository.supportsJournal()
                core.update { it.copy(journalAvailable = available) }
            }
        }
    }

    fun onForeground() {
        if (!lastOnline || core.current.journalAvailable) return
        core.scope.launch {
            val available = lastOnline && repository.supportsJournal()
            core.update { it.copy(journalAvailable = available) }
        }
    }

    override fun openJournal() {
        val state = core.current
        if (!state.journalAvailable) return
        core.update {
            it.copy(
                barsShown = false,
                journalEditor = JournalEditorState(
                    clientId = Uuid.random().toString(),
                    isEditing = false,
                    capturedPercent = state.percent.toDouble(),
                ),
            )
        }
    }

    override fun updateJournalBody(text: String) {
        val clipped = text.take(BookJournalRepository.BodyMaxLength)
        core.update { it.copy(journalEditor = it.journalEditor?.copy(body = clipped, error = false)) }
    }

    override fun updateJournalQuote(text: String) {
        val clipped = text.take(BookJournalRepository.QuoteMaxLength)
        core.update { it.copy(journalEditor = it.journalEditor?.copy(quote = clipped, error = false)) }
    }

    override fun toggleJournalQuote() {
        core.update { state ->
            state.copy(journalEditor = state.journalEditor?.let { it.copy(quoteExpanded = !it.quoteExpanded) })
        }
    }

    override fun saveJournal() {
        val editor = core.current.journalEditor ?: return
        if (!editor.canSave) return
        core.update { it.copy(journalEditor = editor.copy(saving = true, error = false)) }
        core.scope.launch {
            val result = repository.create(
                bookId = core.bookId,
                clientId = editor.clientId,
                draft = BookJournalDraft(
                    body = editor.body,
                    quote = editor.quote.takeIf { it.isNotBlank() },
                    positionPercent = editor.capturedPercent,
                ),
                createdAt = Clock.System.now(),
            )
            when (result) {
                is ApiResult.Success -> {
                    changes.changed()
                    core.update { state ->
                        val nextEditor = if (state.journalEditor?.clientId == editor.clientId) {
                            null
                        } else {
                            state.journalEditor
                        }
                        state.copy(journalEditor = nextEditor, journalSaved = true)
                    }
                }
                is ApiResult.Failure -> {
                    val stillSupported = repository.supportsJournal()
                    core.update { state ->
                        if (!stillSupported) {
                            state.copy(journalAvailable = false, journalEditor = null)
                        } else if (state.journalEditor?.clientId == editor.clientId) {
                            state.copy(journalEditor = editor.copy(saving = false, error = true))
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    override fun closeJournal() {
        core.update { it.copy(journalEditor = null) }
    }

    override fun journalSavedShown() {
        core.update { it.copy(journalSaved = false) }
    }
}

@Composable
internal fun ComicJournalSnackbar(saved: Boolean, onShown: () -> Unit, modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    val message = stringResource(UiRes.string.journal_saved_snackbar)
    LaunchedEffect(saved) {
        if (!saved) return@LaunchedEffect
        snackbar.showSnackbar(message = message, duration = SnackbarDuration.Short)
        onShown()
    }
    SnackbarHost(
        hostState = snackbar,
        modifier = modifier.windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        ),
    )
}

@Composable
internal fun ComicJournalEditor(state: ComicReaderUiState, actions: ComicJournalActions) {
    state.journalEditor?.let { editor ->
        ComicsBackHandler(onBack = actions::closeJournal)
        JournalEditorModal(
            state = editor,
            onBodyChange = actions::updateJournalBody,
            onQuoteChange = actions::updateJournalQuote,
            onToggleQuote = actions::toggleJournalQuote,
            onSave = actions::saveJournal,
            onDismiss = actions::closeJournal,
        )
    }
}
