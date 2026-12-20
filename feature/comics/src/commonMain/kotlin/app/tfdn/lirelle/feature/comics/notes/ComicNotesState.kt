package app.tfdn.lirelle.feature.comics.notes

import app.tfdn.lirelle.core.reader.marks.HighlightColour
import app.tfdn.lirelle.core.reader.marks.MarkId
import kotlin.time.Instant

/** Maximum length of a comic page note, matching the EPUB reader's note limit. */
internal const val ComicNoteMaxLength = 4_000

/** One page-level note on a comic or DjVu page; [page] is a 0-based page index. */
data class ComicPageNote(
    val id: MarkId,
    val page: Int,
    val note: String,
    val color: String,
    val createdAt: Instant,
)

/** One marker drawn on the page slider for a page that holds at least one note. */
data class ComicNoteMarker(val page: Int, val color: String)

/**
 * The add/edit sheet for one comic page note.
 *
 * @property editId null when creating a new note; the edited note's id otherwise.
 * @property page the 0-based page this note is attached to.
 * @property spreadPages 0-based pages on screen in visual left-to-right order (2 entries on a spread when adding).
 * @property initialNote the saved note text (empty when creating).
 * @property draft what the user has typed so far.
 * @property initialColor the saved colour (`#RRGGBB`).
 * @property color the chosen colour (`#RRGGBB`).
 */
data class ComicNoteEditorUi(
    val editId: MarkId?,
    val page: Int,
    val spreadPages: List<Int>,
    val initialNote: String,
    val draft: String,
    val initialColor: String,
    val color: String,
    val confirmDiscard: Boolean = false,
) {
    val isEdit: Boolean get() = editId != null

    val dirty: Boolean
        get() = draft.trim() != initialNote.trim() || !color.equals(initialColor, ignoreCase = true)

    val canSave: Boolean
        get() = draft.trim().isNotEmpty() && (!isEdit || dirty)
}

/**
 * Page notes shown in the comics reader (BookOrbit 3.11.0+ on comic and DjVu files).
 *
 * @property offered whether the Notes button appears in the top bar.
 * @property canCreate whether new notes can be created (false when offline without confirmed server support).
 * @property items page notes in `(page, createdAt)` order.
 * @property sheetOpen whether the notes list sheet is open.
 * @property editor the active add/edit sheet, or null.
 * @property undoDelete id of a note just deleted, offered for undo; null otherwise.
 */
data class ComicNotesState(
    val offered: Boolean = false,
    val canCreate: Boolean = false,
    val items: List<ComicPageNote> = emptyList(),
    val sheetOpen: Boolean = false,
    val editor: ComicNoteEditorUi? = null,
    val undoDelete: MarkId? = null,
) {
    /** Distinct noted pages within `0 until pageCount`, coloured by the latest note on each page. */
    fun markers(pageCount: Int): List<ComicNoteMarker> {
        if (pageCount <= 0 || items.isEmpty()) return emptyList()
        val byPage = linkedMapOf<Int, String>()
        items.forEach { item ->
            if (item.page in 0 until pageCount) {
                byPage[item.page] = HighlightColour.display(item.color)
            }
        }
        return byPage.entries.map { (page, color) -> ComicNoteMarker(page, color) }
    }

    /** Display colour of the latest note on any of [pages], or null when none of those pages has a note. */
    fun indicatorColor(pages: List<Int>): String? {
        if (pages.isEmpty() || items.isEmpty()) return null
        val pageSet = pages.toSet()
        return items.lastOrNull { it.page in pageSet }?.let { HighlightColour.display(it.color) }
    }
}
