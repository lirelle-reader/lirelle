package app.tfdn.lirelle.feature.comics.notes

import app.tfdn.lirelle.core.comics.settings.Direction
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.reader.marks.Highlight
import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.core.reader.marks.MarkId
import app.tfdn.lirelle.core.reader.marks.Marks
import app.tfdn.lirelle.feature.comics.ComicCore
import app.tfdn.lirelle.feature.comics.ComicNotesListActions
import app.tfdn.lirelle.feature.comics.Turning
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.toJavaInstant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Page-level notes for comic and DjVu albums on BookOrbit 3.11.0+. Reuses the offline-first [Marks] store,
 * outbox and undo-delete pipeline shared with the EPUB reader.
 */
internal class ComicNotesPart(
    private val core: ComicCore,
    private val marks: Marks,
    private val turning: Turning,
    lasting: CoroutineScope,
) : ComicNotesListActions {

    private val writes = ComicNoteWrites(lasting, marks)
    private var collectJob: Job? = null
    private var fileId: FileId? = null
    private var eligible: Boolean = false
    private var serverSupported: Boolean = false

    val editor = ComicNoteEditorPart(
        core = core,
        activeFile = { fileId },
        launchWrite = writes::launch,
        onDelete = ::deleteNote,
    )

    /** Starts watching and refreshing page notes once the album's file and kind are known. */
    fun onOpened(fileId: FileId, kind: PagedKind) {
        this.fileId = fileId
        eligible = kind == PagedKind.Comic || kind == PagedKind.Djvu
        if (!eligible) {
            collectJob?.cancel()
            collectJob = null
            serverSupported = false
            core.update { it.copy(notes = ComicNotesState()) }
            return
        }
        if (collectJob == null) {
            collectJob = core.scope.launch {
                marks.of(core.bookId).collect { held ->
                    val pageNotes = held.highlights.mapNotNull { it.toComicPageNote() }
                    core.update {
                        it.copy(
                            notes = it.notes.copy(
                                offered = serverSupported || pageNotes.isNotEmpty(),
                                canCreate = serverSupported,
                                items = pageNotes,
                            ),
                        )
                    }
                }
            }
        }
        onForeground()
    }

    /** Refreshes marks on foreground, retrying server capability lookup if it had not succeeded yet. */
    fun onForeground() {
        val id = fileId ?: return
        if (!eligible) return
        core.scope.launch {
            if (!serverSupported) {
                serverSupported = marks.supportsPageNotes()
                core.update {
                    it.copy(
                        notes = it.notes.copy(
                            offered = serverSupported || it.notes.items.isNotEmpty(),
                            canCreate = serverSupported,
                        ),
                    )
                }
                if (serverSupported) marks.refresh(core.bookId, id, force = true)
            } else {
                marks.refresh(core.bookId, id, force = false)
            }
        }
    }

    override fun openNotesSheet() {
        if (!core.current.notes.offered) return
        core.update { it.copy(notes = it.notes.copy(sheetOpen = true, undoDelete = null)) }
        val id = fileId ?: return
        if (serverSupported) core.scope.launch { marks.refresh(core.bookId, id, force = false) }
    }

    override fun closeNotesSheet() {
        core.update { it.copy(notes = it.notes.copy(sheetOpen = false, undoDelete = null)) }
    }

    override fun startNewNote() {
        if (!core.current.notes.canCreate) return
        val spread = core.current.spread
        val first = spread?.first ?: core.page
        val pages = spread?.let { visualSpreadPages(it.pages, core.current.settings.direction) } ?: listOf(first)
        val colour = editor.lastColour
        core.update {
            it.copy(
                notes = it.notes.copy(
                    editor = ComicNoteEditorUi(null, first, pages, "", "", colour, colour),
                ),
            )
        }
    }

    override fun startEditNote(id: MarkId) {
        val note = core.current.notes.items.firstOrNull { it.id == id } ?: return
        val colour = HighlightColour.display(note.color)
        core.update {
            it.copy(
                notes = it.notes.copy(
                    editor = ComicNoteEditorUi(
                        editId = note.id,
                        page = note.page,
                        spreadPages = listOf(note.page),
                        initialNote = note.note,
                        draft = note.note,
                        initialColor = colour,
                        color = colour,
                    ),
                ),
            )
        }
    }

    override fun deleteNote(id: MarkId) {
        core.update { state ->
            val currentEditor = if (state.notes.editor?.editId == id) null else state.notes.editor
            state.copy(notes = state.notes.copy(editor = currentEditor, undoDelete = id))
        }
        writes.launch { deleteHighlight(core.bookId, id) }
    }

    override fun undoDeleteNote() {
        val id = core.current.notes.undoDelete ?: return
        core.update { it.copy(notes = it.notes.copy(undoDelete = null)) }
        writes.launch { undoDeleteHighlight(core.bookId, id) }
    }

    override fun dismissUndoNote(id: MarkId) {
        core.update { state ->
            if (state.notes.undoDelete == id) state.copy(notes = state.notes.copy(undoDelete = null)) else state
        }
    }

    override fun jumpToNote(page: Int) {
        core.update { it.copy(notes = it.notes.copy(sheetOpen = false, undoDelete = null)) }
        turning.goTo(page)
    }
}

/** Serialises writes in [scope] so an undo never overtakes the delete it undoes, even on leave. */
private class ComicNoteWrites(private val scope: CoroutineScope, private val marks: Marks) {
    private val lock = Mutex()

    fun launch(block: suspend Marks.() -> Unit) {
        scope.launch {
            lock.withLock {
                runCatching { marks.block() }.onFailure { if (it is CancellationException) throw it }
            }
        }
    }
}

private fun Highlight.toComicPageNote(): ComicPageNote? {
    val pageIndex = page ?: return null
    val body = note?.takeIf { it.isNotBlank() } ?: return null
    return ComicPageNote(id = id, page = pageIndex, note = body, color = color, createdAt = createdAt.toJavaInstant())
}

/** Pages of a spread in visual left-to-right order so the left button matches the left page on screen. */
internal fun visualSpreadPages(pages: List<Int>, direction: Direction): List<Int> =
    if (pages.size == 2 && direction == Direction.RightToLeft) pages.reversed() else pages
