package app.tfdn.lirelle.feature.comics.notes

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.NewHighlight
import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.core.reader.marks.MarkId
import app.tfdn.lirelle.core.reader.marks.Marks
import app.tfdn.lirelle.feature.comics.ComicCore
import app.tfdn.lirelle.feature.comics.ComicNoteEditorActions

/**
 * State and actions of the add/edit sheet for one comic page note, parallel to the EPUB reader's
 * `HighlightPanelPart`.
 */
internal class ComicNoteEditorPart(
    private val core: ComicCore,
    private val activeFile: () -> FileId?,
    private val launchWrite: (suspend Marks.() -> Unit) -> Unit,
    private val onDelete: (MarkId) -> Unit,
) : ComicNoteEditorActions {

    internal var lastColour: String = HighlightColour.Yellow.hex
        private set

    override fun selectNotePage(page: Int) {
        updateEditor { if (page in it.spreadPages) it.copy(page = page) else it }
    }

    override fun setNoteColour(color: String) {
        lastColour = color
        updateEditor { it.copy(color = color) }
    }

    override fun editNoteText(text: String) {
        updateEditor { it.copy(draft = text) }
    }

    override fun saveNote() {
        val editor = core.current.notes.editor ?: return
        val trimmed = editor.draft.trim()
        if (trimmed.isEmpty()) return
        val file = activeFile() ?: return
        lastColour = editor.color
        core.update { it.copy(notes = it.notes.copy(editor = null)) }
        val editId = editor.editId
        if (editId == null) {
            val highlight = NewHighlight(
                cfi = null,
                fileId = file,
                color = editor.color,
                note = trimmed,
                chapterTitle = null,
                page = editor.page,
            )
            launchWrite { addHighlight(core.bookId, highlight) }
        } else {
            val noteChanged = trimmed != editor.initialNote.trim()
            val colourChanged = !editor.color.equals(editor.initialColor, ignoreCase = true)
            launchWrite {
                if (noteChanged) setNote(core.bookId, editId, trimmed)
                if (colourChanged) recolour(core.bookId, editId, editor.color)
            }
        }
    }

    override fun deleteNote(id: MarkId) = onDelete(id)

    override fun closeNoteEditor() {
        val editor = core.current.notes.editor ?: return
        if (editor.dirty) {
            updateEditor { it.copy(confirmDiscard = true) }
        } else {
            core.update { it.copy(notes = it.notes.copy(editor = null)) }
        }
    }

    override fun discardNoteEditor() {
        core.update { it.copy(notes = it.notes.copy(editor = null)) }
    }

    override fun keepEditingNote() {
        updateEditor { it.copy(confirmDiscard = false) }
    }

    private fun updateEditor(transform: (ComicNoteEditorUi) -> ComicNoteEditorUi) {
        core.update { state ->
            val editor = state.notes.editor ?: return@update state
            state.copy(notes = state.notes.copy(editor = transform(editor)))
        }
    }
}
