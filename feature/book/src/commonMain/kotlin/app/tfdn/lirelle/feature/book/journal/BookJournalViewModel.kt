package app.tfdn.lirelle.feature.book.journal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import app.tfdn.lirelle.core.library.model.BookJournalStatus
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.ui.journal.JournalEditorState
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** UI state for a book's reading journal on the book detail screen. */
data class BookJournalUiState(
    val supported: Boolean = false,
    val loading: Boolean = false,
    val loadError: Boolean = false,
    val trashLoadError: Boolean = false,
    val activeEntries: List<BookJournalEntry> = emptyList(),
    val trashedEntries: List<BookJournalEntry> = emptyList(),
    val sheetOpen: Boolean = false,
    val filter: BookJournalStatus = BookJournalStatus.Active,
    val editor: JournalEditorState? = null,
    val pendingPurgeClientId: String? = null,
    val busyClientIds: Set<String> = emptySet(),
    val actionError: Boolean = false,
    val undoTrashedClientId: String? = null,
)

@Suppress("TooManyFunctions")
@AssistedInject
class BookJournalViewModel(
    @Assisted bookIdText: String,
    private val repository: BookJournalRepository,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey(Factory::class)
    @ContributesIntoMap(ViewModelScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(bookIdText: String): BookJournalViewModel
    }

    private val bookId = BookId(bookIdText)
    private var loadedOnce = false
    private var away = false
    private var generation = 0L
    private var activeRefreshGeneration: Long? = null
    private var pendingMutations = 0

    private val _state = MutableStateFlow(BookJournalUiState())
    val state: StateFlow<BookJournalUiState> = _state.asStateFlow()

    /**
     * Loads the journal once when the book page is online; retries if the previous attempt failed or was
     * unsupported.
     */
    fun loadIfNeeded() {
        if (loadedOnce && _state.value.supported && !_state.value.loadError) return
        loadedOnce = true
        refresh()
    }

    /** Marks the screen as hidden so returning to it triggers a background refresh. */
    fun onHidden() {
        away = true
    }

    /** Refreshes the journal silently when returning to a screen that was previously hidden. */
    fun onShown() {
        val back = away
        away = false
        if (back && loadedOnce && pendingMutations == 0) refresh()
    }

    /** Reloads support status and active/trashed entries from the server. */
    fun refresh() {
        val myGeneration = ++generation
        activeRefreshGeneration = myGeneration
        viewModelScope.launch {
            val supported = repository.supportsJournal()
            if (myGeneration != generation) return@launch
            if (!supported) {
                if (activeRefreshGeneration == myGeneration) activeRefreshGeneration = null
                _state.update { it.copy(supported = false, loading = false, loadError = false, trashLoadError = false) }
                return@launch
            }
            _state.update { it.copy(supported = true, loading = true, loadError = false, trashLoadError = false) }
            val activeDeferred = async { repository.list(bookId, BookJournalStatus.Active) }
            val trashedDeferred = async { repository.list(bookId, BookJournalStatus.Trashed) }
            val activeResult = activeDeferred.await()
            val trashedResult = trashedDeferred.await()
            if (myGeneration != generation) return@launch
            if (activeRefreshGeneration == myGeneration) activeRefreshGeneration = null
            if (!repository.supportsJournal()) {
                _state.update { BookJournalUiState(supported = false) }
                return@launch
            }
            if (activeResult is ApiResult.Success) {
                val trashedOk = trashedResult is ApiResult.Success
                _state.update {
                    it.copy(
                        supported = true,
                        loading = false,
                        loadError = false,
                        trashLoadError = !trashedOk,
                        activeEntries = activeResult.value,
                        trashedEntries = if (trashedOk) trashedResult.value else it.trashedEntries,
                    )
                }
            } else {
                _state.update { it.copy(loading = false, loadError = true) }
            }
        }
    }

    private fun beginMutation() {
        pendingMutations++
        generation++
        if (activeRefreshGeneration != null) {
            activeRefreshGeneration = null
            _state.update { it.copy(loading = false) }
        }
    }

    private fun endMutation() {
        pendingMutations = (pendingMutations - 1).coerceAtLeast(0)
        generation++
    }

    fun openSheet(filter: BookJournalStatus = BookJournalStatus.Active) {
        _state.update { it.copy(sheetOpen = true, filter = filter, actionError = false) }
    }

    fun closeSheet() {
        _state.update { it.copy(sheetOpen = false, pendingPurgeClientId = null, actionError = false) }
    }

    fun selectFilter(filter: BookJournalStatus) {
        _state.update { it.copy(filter = filter, actionError = false) }
    }

    fun openCreateEditor(reading: BookReading?, listening: PlaybackState?) {
        val percent = reading?.progressPercent?.takeIf { it > 0 }?.toDouble()
            ?: listening?.percentage?.takeIf { it > 0.0 }
        val seconds = listening?.positionMs?.takeIf { it > 0L }?.let { it / MillisPerSecond }
        _state.update {
            it.copy(
                editor = JournalEditorState(
                    clientId = Uuid.random().toString(),
                    isEditing = false,
                    capturedPercent = percent,
                    capturedSeconds = seconds,
                ),
            )
        }
    }

    fun openEditEditor(entry: BookJournalEntry) {
        _state.update {
            it.copy(
                editor = JournalEditorState(
                    clientId = entry.clientId,
                    isEditing = true,
                    body = entry.body,
                    quote = entry.quote.orEmpty(),
                    quoteExpanded = !entry.quote.isNullOrBlank(),
                    capturedChapter = entry.chapterTitle,
                    capturedPercent = entry.positionPercent,
                    capturedSeconds = entry.positionSeconds,
                ),
            )
        }
    }

    fun closeEditor() {
        _state.update { it.copy(editor = null) }
    }

    fun updateEditorBody(text: String) {
        val clipped = text.take(BookJournalRepository.BodyMaxLength)
        _state.update { it.copy(editor = it.editor?.copy(body = clipped, error = false)) }
    }

    fun updateEditorQuote(text: String) {
        val clipped = text.take(BookJournalRepository.QuoteMaxLength)
        _state.update { it.copy(editor = it.editor?.copy(quote = clipped, error = false)) }
    }

    fun toggleQuoteExpanded() {
        _state.update { state ->
            state.copy(editor = state.editor?.let { ed -> ed.copy(quoteExpanded = !ed.quoteExpanded) })
        }
    }

    fun saveEditor() {
        val editor = _state.value.editor ?: return
        if (!editor.canSave) return
        beginMutation()
        _state.update { it.copy(editor = editor.copy(saving = true, error = false)) }
        viewModelScope.launch {
            try {
                val result = if (editor.isEditing) {
                    repository.update(
                        bookId = bookId,
                        clientId = editor.clientId,
                        body = editor.body,
                        quote = editor.quote.takeIf { it.isNotBlank() },
                    )
                } else {
                    repository.create(
                        bookId = bookId,
                        clientId = editor.clientId,
                        draft = BookJournalDraft(
                            body = editor.body,
                            quote = editor.quote.takeIf { it.isNotBlank() },
                            positionPercent = editor.capturedPercent,
                            positionSeconds = editor.capturedSeconds,
                        ),
                        createdAt = Clock.System.now(),
                    )
                }
                when (result) {
                    is ApiResult.Success -> _state.update { state ->
                        val updated = if (editor.isEditing) {
                            state.activeEntries.map {
                                if (it.clientId == result.value.clientId) result.value else it
                            }
                        } else {
                            listOf(result.value) +
                                state.activeEntries.filterNot { it.clientId == result.value.clientId }
                        }
                        state.copy(activeEntries = updated, editor = null, loadError = false)
                    }

                    is ApiResult.Failure -> {
                        if (!repository.supportsJournal()) {
                            _state.update { BookJournalUiState(supported = false) }
                        } else {
                            // Re-open with the draft if the user dismissed the sheet while saving failed.
                            _state.update { it.copy(editor = editor.copy(saving = false, error = true)) }
                        }
                    }
                }
            } finally {
                endMutation()
            }
        }
    }

    fun trash(clientId: String) {
        if (clientId in _state.value.busyClientIds) return
        beginMutation()
        _state.update { it.copy(busyClientIds = it.busyClientIds + clientId, actionError = false) }
        viewModelScope.launch {
            try {
                when (repository.trash(bookId, clientId)) {
                    is ApiResult.Success -> _state.update { state ->
                        val moved = state.activeEntries.firstOrNull { it.clientId == clientId }
                            ?.copy(deletedAt = Clock.System.now())
                        state.copy(
                            busyClientIds = state.busyClientIds - clientId,
                            activeEntries = state.activeEntries.filterNot { it.clientId == clientId },
                            trashedEntries = listOfNotNull(moved) +
                                state.trashedEntries.filterNot { it.clientId == clientId },
                            undoTrashedClientId = clientId,
                        )
                    }

                    is ApiResult.Failure -> handleActionFailure(clientId)
                }
            } finally {
                endMutation()
            }
        }
    }

    fun restore(clientId: String) {
        if (clientId in _state.value.busyClientIds) return
        beginMutation()
        _state.update {
            it.copy(
                busyClientIds = it.busyClientIds + clientId,
                actionError = false,
                undoTrashedClientId = if (it.undoTrashedClientId == clientId) null else it.undoTrashedClientId,
            )
        }
        viewModelScope.launch {
            try {
                when (val result = repository.restore(bookId, clientId)) {
                    is ApiResult.Success -> _state.update { state ->
                        state.copy(
                            busyClientIds = state.busyClientIds - clientId,
                            trashedEntries = state.trashedEntries.filterNot { it.clientId == clientId },
                            activeEntries = (
                                listOf(result.value) +
                                    state.activeEntries.filterNot { it.clientId == clientId }
                                ).sortedByDescending { it.createdAt },
                        )
                    }

                    is ApiResult.Failure -> handleActionFailure(clientId)
                }
            } finally {
                endMutation()
            }
        }
    }

    fun requestPurge(clientId: String) {
        _state.update { it.copy(pendingPurgeClientId = clientId) }
    }

    fun dismissPurge() {
        _state.update { it.copy(pendingPurgeClientId = null) }
    }

    fun confirmPurge() {
        val clientId = _state.value.pendingPurgeClientId ?: return
        if (clientId in _state.value.busyClientIds) return
        beginMutation()
        _state.update {
            it.copy(
                pendingPurgeClientId = null,
                busyClientIds = it.busyClientIds + clientId,
                actionError = false,
            )
        }
        viewModelScope.launch {
            try {
                when (repository.purge(bookId, clientId)) {
                    is ApiResult.Success -> _state.update { state ->
                        state.copy(
                            busyClientIds = state.busyClientIds - clientId,
                            trashedEntries = state.trashedEntries.filterNot { it.clientId == clientId },
                        )
                    }

                    is ApiResult.Failure -> handleActionFailure(clientId)
                }
            } finally {
                endMutation()
            }
        }
    }

    private suspend fun handleActionFailure(clientId: String) {
        if (!repository.supportsJournal()) {
            _state.update { BookJournalUiState(supported = false) }
        } else {
            _state.update { it.copy(busyClientIds = it.busyClientIds - clientId, actionError = true) }
        }
    }

    fun undoShown() {
        _state.update { it.copy(undoTrashedClientId = null) }
    }

    private companion object {
        const val MillisPerSecond = 1000.0
    }
}
