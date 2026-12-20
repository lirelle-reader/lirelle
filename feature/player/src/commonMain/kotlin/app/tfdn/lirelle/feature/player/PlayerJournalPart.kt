package app.tfdn.lirelle.feature.player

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
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.journal.JournalEditorModal
import app.tfdn.lirelle.core.ui.journal.JournalEditorState
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.tfdn.lirelle.core.ui.resources.journal_saved_snackbar

private const val MillisPerSecond = 1000.0
private const val Hundred = 100.0

/** Actions for creating a BookOrbit reading journal entry from the audiobook player. */
interface PlayerJournalActions {
    fun openJournal() = Unit

    fun updateJournalBody(text: String) = Unit

    fun updateJournalQuote(text: String) = Unit

    fun toggleJournalQuote() = Unit

    fun saveJournal() = Unit

    fun closeJournal() = Unit

    fun journalSavedShown() = Unit
}

internal data class PlayerJournalState(
    val supported: Boolean = false,
    val editor: JournalEditorState? = null,
    val saved: Boolean = false,
)

/** Manages quick reading journal entry creation from the audiobook player screen. */
internal class PlayerJournalPart(
    private val repository: BookJournalRepository,
    private val changes: ReadingChanges,
    private val scope: CoroutineScope,
    private val currentState: () -> PlayerUiState,
) : PlayerJournalActions {

    private val mutableState = MutableStateFlow(PlayerJournalState())
    val state: StateFlow<PlayerJournalState> = mutableState.asStateFlow()
    private var capturedBookId: BookId? = null

    fun refreshSupport() {
        scope.launch {
            val supported = repository.supportsJournal()
            mutableState.update { it.copy(supported = supported) }
        }
    }

    override fun openJournal() {
        val ui = currentState()
        val bookId = ui.bookId ?: return
        if (!ui.journalAvailable) return
        capturedBookId = bookId
        val seconds = ui.bookTimeMs.takeIf { it > 0L }?.let { it / MillisPerSecond }
        val percent = ui.bookPercent ?: ui.totalMs?.takeIf { it > 0L }?.let { ui.bookTimeMs * Hundred / it }
        val chapter = ui.chapterTitle.takeIf { it.isNotBlank() }
        mutableState.update {
            it.copy(
                editor = JournalEditorState(
                    clientId = Uuid.random().toString(),
                    isEditing = false,
                    capturedChapter = chapter,
                    capturedPercent = percent,
                    capturedSeconds = seconds,
                ),
            )
        }
    }

    override fun updateJournalBody(text: String) {
        val clipped = text.take(BookJournalRepository.BodyMaxLength)
        mutableState.update { it.copy(editor = it.editor?.copy(body = clipped, error = false)) }
    }

    override fun updateJournalQuote(text: String) {
        val clipped = text.take(BookJournalRepository.QuoteMaxLength)
        mutableState.update { it.copy(editor = it.editor?.copy(quote = clipped, error = false)) }
    }

    override fun toggleJournalQuote() {
        mutableState.update { s ->
            s.copy(editor = s.editor?.let { it.copy(quoteExpanded = !it.quoteExpanded) })
        }
    }

    override fun saveJournal() {
        val editor = mutableState.value.editor ?: return
        val bookId = capturedBookId ?: return
        if (!editor.canSave) return
        mutableState.update { it.copy(editor = editor.copy(saving = true, error = false)) }
        scope.launch {
            val result = repository.create(
                bookId = bookId,
                clientId = editor.clientId,
                draft = BookJournalDraft(
                    body = editor.body,
                    quote = editor.quote.takeIf { it.isNotBlank() },
                    chapterTitle = editor.capturedChapter,
                    positionPercent = editor.capturedPercent,
                    positionSeconds = editor.capturedSeconds,
                ),
                createdAt = Clock.System.now(),
            )
            when (result) {
                is ApiResult.Success -> {
                    changes.changed()
                    mutableState.update { s ->
                        val same = s.editor?.clientId == editor.clientId
                        if (same) capturedBookId = null
                        s.copy(editor = if (same) null else s.editor, saved = true)
                    }
                }
                is ApiResult.Failure -> {
                    val stillSupported = repository.supportsJournal()
                    mutableState.update { s ->
                        if (!stillSupported) {
                            capturedBookId = null
                            s.copy(supported = false, editor = null)
                        } else if (s.editor?.clientId == editor.clientId) {
                            s.copy(editor = editor.copy(saving = false, error = true))
                        } else {
                            s
                        }
                    }
                }
            }
        }
    }

    override fun closeJournal() {
        capturedBookId = null
        mutableState.update { it.copy(editor = null) }
    }

    override fun journalSavedShown() {
        mutableState.update { it.copy(saved = false) }
    }
}

@Composable
internal fun PlayerJournalSnackbar(saved: Boolean, onShown: () -> Unit, modifier: Modifier = Modifier) {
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
internal fun PlayerJournalEditor(state: PlayerUiState, actions: PlayerJournalActions) {
    state.journalEditor?.let { editor ->
        JournalEditorModal(
            state = editor,
            onBodyChange = actions::updateJournalBody,
            onQuoteChange = actions::updateJournalQuote,
            onToggleQuote = actions::toggleJournalQuote,
            onSave = actions::saveJournal,
            onDismiss = actions::closeJournal,
            preferTimePosition = true,
        )
    }
}
