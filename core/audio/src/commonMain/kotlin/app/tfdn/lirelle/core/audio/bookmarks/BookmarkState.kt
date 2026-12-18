package app.tfdn.lirelle.core.audio.bookmarks

import app.tfdn.lirelle.core.audio.bookmarks.BookmarkChange.Add
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.audio.bookmarks.BookmarkChange.Delete
import app.tfdn.lirelle.core.audio.bookmarks.BookmarkChange.Edit
import app.tfdn.lirelle.core.library.model.AudioBookmark

/**
 * How many renamed bookmarks are remembered: enough for the changes a screen can still make under the id it showed
 * (an "Undo" snackbar, an edit dialog), which come within seconds of the answer.
 */
private const val RenamesKept = 32

/** A book's list as the server last gave it; [version] counts the answers settled into it. */
internal data class ServerBook(val bookmarks: List<AudioBookmark> = emptyList(), val version: Int = 0)

/** A bookmark the app named [from] that the server answered as [to]. */
internal data class Renamed(val bookId: BookId, val from: String, val to: String)

/**
 * Everything kept: each book's server list, the changes waiting, oldest first, and the last bookmarks [renamed] by
 * the server's answer to their add.
 */
internal data class BookmarkState(
    val books: Map<BookId, ServerBook> = emptyMap(),
    val changes: List<BookmarkChange> = emptyList(),
    val renamed: List<Renamed> = emptyList(),
) {
    fun book(bookId: BookId): KeptBook {
        val server = books[bookId] ?: ServerBook()
        return KeptBook(server.bookmarks, changes.filter { it.bookId == bookId }, server.version)
    }

    /**
     * A new edit takes the place of the edits of the bookmark still waiting: each sends the whole title and
     * note, so only the latest matters, and two equal changes never wait side by side. A change made under the id a
     * screen showed before the server renamed the bookmark goes to the server's id.
     */
    fun recorded(made: BookmarkChange): BookmarkState = when (val change = made.renamedBy(renamed)) {
        is Add -> copy(changes = changes + change)
        is Edit -> copy(changes = changes.filterNot { it is Edit && it.isOf(change.bookId, change.id) } + change)
        is Delete -> deleted(change)
    }

    /** The waiting add of the bookmark, stamped, with the state that keeps it so; null when none waits. */
    fun stamped(bookId: BookId, id: String): Pair<BookmarkState, Add?> {
        val waiting = changes.firstOrNull { it is Add && it.isOf(bookId, id) } as Add? ?: return this to null
        val stamped = waiting.copy(attempted = true)
        return copy(changes = changes.map { if (it === waiting) stamped else it }) to stamped
    }

    /**
     * [change] leaves the queue and [answer] goes into the book's list. A source may answer an add under an id of its
     * own (Audiobookshelf names a bookmark by its time): the bookmark's edits and delete made while the add was on
     * its way then go to that id, kept with the queue so that they reach the right bookmark after a restart too, and
     * the rename is remembered for the changes still made under the id the screens showed. A source keeping the
     * app's id (BookOrbit) changes nothing.
     */
    fun settled(change: BookmarkChange, answer: Settled): BookmarkState {
        val to = (answer as? Settled.Holds)?.bookmark?.id?.takeIf { change is Add && it != change.id }
        val left = copy(changes = changes - change)
            .let { if (to == null) it else it.withRename(change.bookId, change.id, to) }
        return when (answer) {
            is Settled.Holds -> left.withBook(change.bookId) { list ->
                list.filterNot { it.id == answer.bookmark.id } + answer.bookmark
            }
            is Settled.Gone -> left.withBook(answer.bookId) { list -> list.filterNot { it.id == answer.id } }
            Settled.Unknown -> left
        }
    }

    fun forgot(bookId: BookId, id: String) = copy(changes = changes.filterNot { it.isOf(bookId, id) })

    fun keptServer(bookId: BookId, list: List<AudioBookmark>, version: Int): BookmarkState {
        val server = books[bookId] ?: ServerBook()
        return if (server.version != version) this else copy(books = books + (bookId to server.copy(bookmarks = list)))
    }

    private fun withRename(bookId: BookId, from: String, to: String): BookmarkState {
        val rename = Renamed(bookId, from, to)
        return copy(
            changes = changes.map { if (it.isOf(bookId, from)) it.withId(to) else it },
            renamed = (renamed.filterNot { it.bookId == bookId && it.from == from } + rename).takeLast(RenamesKept),
        )
    }

    /** Edits wait no more; an add never attempted goes with them, and then nothing is left to send. */
    private fun deleted(change: Delete): BookmarkState {
        val left = changes.filterNot { it is Edit && it.isOf(change.bookId, change.id) }
        val mine = left.filter { it.isOf(change.bookId, change.id) }
        return when {
            mine.any { it is Add && !it.attempted } -> copy(changes = left - mine.toSet())
            mine.any { it is Delete } -> copy(changes = left)
            else -> copy(changes = left + change)
        }
    }

    private fun withBook(bookId: BookId, transform: (List<AudioBookmark>) -> List<AudioBookmark>): BookmarkState {
        val server = books[bookId] ?: ServerBook()
        val list = transform(server.bookmarks).sortedWith(AudioBookmark.PositionOrder)
        val changed = ServerBook(list, version = server.version + 1)
        return copy(books = books + (bookId to changed))
    }
}

private fun BookmarkChange.isOf(bookId: BookId, id: String) = this.bookId == bookId && this.id == id

private fun BookmarkChange.withId(id: String): BookmarkChange = when (this) {
    is Add -> copy(bookmark = bookmark.copy(id = id))
    is Edit -> copy(id = id)
    is Delete -> copy(id = id)
}

/** This change under the server's id, when [renamed] says the bookmark it names was renamed. */
private fun BookmarkChange.renamedBy(renamed: List<Renamed>): BookmarkChange =
    renamed.lastOrNull { it.bookId == bookId && it.from == id }?.let { withId(it.to) } ?: this

/** Waiting adds shown with what the device has, waiting edits over the title and note, waiting deletes hidden. */
internal fun overlay(server: List<AudioBookmark>, changes: List<BookmarkChange>): List<AudioBookmark> {
    val shown = LinkedHashMap<String, AudioBookmark>()
    server.forEach { shown[it.id] = it }
    for (change in changes) {
        when (change) {
            is Add -> if (change.id !in shown) shown[change.id] = change.bookmark
            is Edit -> shown[change.id]?.let { shown[change.id] = it.copy(title = change.title, note = change.note) }
            is Delete -> shown -= change.id
        }
    }
    return shown.values.sortedWith(AudioBookmark.PositionOrder)
}
