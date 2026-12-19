package app.tfdn.lirelle.feature.reader

import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.ui.journal.JournalEditorState
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val Hundred = 100.0

/** Actions for creating a BookOrbit reading journal entry from the EPUB reader. */
interface ReaderJournalActions {
    fun openJournal() = Unit

    fun updateJournalBody(text: String) = Unit

    fun updateJournalQuote(text: String) = Unit

    fun toggleJournalQuote() = Unit

    fun saveJournal() = Unit

    fun closeJournal() = Unit

    fun journalSavedShown() = Unit
}

/**
 * Manages quick reading journal entry creation from the EPUB reader (bottom bar pill and text
 * selection bar). Silently unavailable when offline or when the server does not support journal.
 */
@Suppress("TooManyFunctions") // Implements 7 ReaderJournalActions + reader lifecycle hooks.
internal class ReaderJournalPart(
    private val core: ReaderCore,
    private val repository: BookJournalRepository,
    private val network: StateFlow<NetworkState>,
    private val changes: ReadingChanges,
) : ReaderJournalActions {

    fun start() {
        core.scope.launch {
            network.collect { net ->
                val available = net.online && repository.supportsJournal()
                core.update { it.copy(journalAvailable = available) }
            }
        }
    }

    fun onResumed() {
        if (!network.value.online || core.current.journalAvailable) return
        core.scope.launch {
            val available = network.value.online && repository.supportsJournal()
            core.update { it.copy(journalAvailable = available) }
        }
    }

    override fun openJournal() {
        val state = core.current
        if (!state.journalAvailable) return
        val chapter = state.location?.chapter ?: core.sectionIndex?.let(state.sectionLabels::getOrNull)
        core.update {
            it.copy(
                controlsShown = false,
                journalEditor = newReaderJournalEditor(
                    quote = null,
                    cfi = core.lastCfi,
                    chapterTitle = chapter,
                    fraction = state.location?.fraction,
                ),
            )
        }
    }

    fun openFromSelection(selection: SelectionUi) {
        val state = core.current
        if (!state.journalAvailable) return
        val chapter = state.sectionLabels.getOrNull(selection.sectionIndex) ?: state.location?.chapter
        core.update {
            it.copy(
                controlsShown = false,
                journalEditor = newReaderJournalEditor(
                    quote = selection.text.take(BookJournalRepository.QuoteMaxLength),
                    cfi = selection.cfi,
                    chapterTitle = chapter,
                    fraction = state.location?.fraction,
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
                    chapterTitle = editor.capturedChapter,
                    positionPercent = editor.capturedPercent,
                    cfi = editor.capturedCfi,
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

    fun onBack(): Boolean {
        if (core.current.journalEditor == null) return false
        closeJournal()
        return true
    }
}

private fun newReaderJournalEditor(
    quote: String?,
    cfi: String?,
    chapterTitle: String?,
    fraction: Double?,
) = JournalEditorState(
    clientId = Uuid.random().toString(),
    isEditing = false,
    quote = quote.orEmpty(),
    quoteExpanded = !quote.isNullOrBlank(),
    capturedChapter = chapterTitle,
    capturedPercent = fraction?.let { it * Hundred },
    capturedCfi = cfi,
)
