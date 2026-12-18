package app.tfdn.lirelle.core.library.model

import app.tfdn.lirelle.core.ids.BookId
import kotlin.time.Instant

/** Kind of entry aggregated in the library-wide Notebook. */
enum class NotebookEntryKind(val apiName: String) {
    Highlight("highlight"),
    Journal("journal"),
    Bookmark("bookmark"),
    Review("review"),
    ;

    companion object {
        fun fromApi(raw: String): NotebookEntryKind? = entries.firstOrNull { it.apiName == raw }
    }
}

/** Ordering applied to the Notebook entries stream. */
enum class NotebookSort(val apiName: String) {
    Newest("newest"),
    Oldest("oldest"),
    Edited("edited"),
}

/** Compact book descriptor returned once per Notebook page in a sidecar map. */
data class NotebookBookLabel(
    val id: BookId,
    val title: String,
    val author: String?,
    val hasCover: Boolean,
    val coverVersion: String?,
    val coverAspectRatio: String?,
    val readFileFormat: String?,
    val hasAudio: Boolean,
)

/** Count for a single highlight colour in the Notebook overview or per-book colour mix. */
data class NotebookColorCount(
    val color: String,
    val count: Int,
)

/** Count for a single annotation origin (`web`, `kobo`, `koreader`, etc.). */
data class NotebookOriginCount(
    val origin: String,
    val count: Int,
)

/** Global counts behind the Notebook filter chips. */
data class NotebookOverview(
    val total: Int,
    val highlights: Int,
    val journal: Int,
    val bookmarks: Int,
    val reviews: Int,
    val starred: Int,
    val withNotes: Int,
    val approximate: Int,
    val books: Int,
    val colors: List<NotebookColorCount>,
    val origins: List<NotebookOriginCount>,
)

/** One entry in the Notebook stream (highlight, journal, bookmark, or review). */
sealed interface NotebookEntry {
    val kind: NotebookEntryKind
    val key: String
    val bookId: BookId
    val createdAt: Instant
    val updatedAt: Instant

    data class Highlight(
        override val key: String,
        override val bookId: BookId,
        override val createdAt: Instant,
        override val updatedAt: Instant,
        val text: String,
        val color: String,
        val style: String,
        val note: String?,
        val chapterTitle: String?,
        val origin: String,
        val starred: Boolean,
    ) : NotebookEntry {
        override val kind: NotebookEntryKind = NotebookEntryKind.Highlight
    }

    data class Journal(
        override val key: String,
        override val bookId: BookId,
        override val createdAt: Instant,
        override val updatedAt: Instant,
        val body: String,
        val quote: String?,
        val chapterTitle: String?,
        val positionPercent: Double?,
        val positionSeconds: Int?,
    ) : NotebookEntry {
        override val kind: NotebookEntryKind = NotebookEntryKind.Journal
    }

    data class Bookmark(
        override val key: String,
        override val bookId: BookId,
        override val createdAt: Instant,
        override val updatedAt: Instant,
        val title: String,
        val note: String?,
        val positionSeconds: Int?,
        val origin: String,
    ) : NotebookEntry {
        override val kind: NotebookEntryKind = NotebookEntryKind.Bookmark
    }

    data class Review(
        override val key: String,
        override val bookId: BookId,
        override val createdAt: Instant,
        override val updatedAt: Instant,
        val body: String,
        val rating: Double?,
    ) : NotebookEntry {
        override val kind: NotebookEntryKind = NotebookEntryKind.Review
    }
}

/** Query filters applied to Notebook entries and overview. */
data class NotebookFilter(
    val kinds: Set<NotebookEntryKind> = emptySet(),
    val colors: Set<String> = emptySet(),
    val starredOnly: Boolean = false,
    val hasNoteOnly: Boolean = false,
    val bookId: BookId? = null,
    val query: String = "",
    val sort: NotebookSort = NotebookSort.Newest,
)

/** Cursor-paged Notebook entries response with sidecar book labels. */
data class NotebookEntriesPage(
    val items: List<NotebookEntry>,
    val books: Map<BookId, NotebookBookLabel>,
    val nextCursor: String?,
)

/** One book row in the "By book" tab of the Notebook. */
data class NotebookBookRow(
    val book: NotebookBookLabel,
    val highlights: Int,
    val journal: Int,
    val bookmarks: Int,
    val hasReview: Boolean,
    val colors: List<NotebookColorCount>,
    val lastActivityAt: Instant,
    val latest: NotebookEntry?,
) {
    val totalEntries: Int
        get() = highlights + journal + bookmarks + if (hasReview) 1 else 0
}

/** Cursor-paged books response for the "By book" Notebook tab. */
data class NotebookBooksPage(
    val items: List<NotebookBookRow>,
    val nextCursor: String?,
)

/** Daily or shuffled review deck of highlights. */
data class NotebookReviewDeck(
    val items: List<NotebookEntry.Highlight>,
    val books: Map<BookId, NotebookBookLabel>,
)

/** Group of entries written on the same calendar day in a given past year. */
data class NotebookOnThisDayYear(
    val year: Int,
    val items: List<NotebookEntry>,
)

/** Past-year memories for a given month and day. */
data class NotebookOnThisDay(
    val date: String,
    val years: List<NotebookOnThisDayYear>,
    val books: Map<BookId, NotebookBookLabel>,
)
