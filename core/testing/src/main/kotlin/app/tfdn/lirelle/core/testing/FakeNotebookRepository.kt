package app.tfdn.lirelle.core.testing

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.model.NotebookBookLabel
import app.tfdn.lirelle.core.library.model.NotebookBookRow
import app.tfdn.lirelle.core.library.model.NotebookBooksPage
import app.tfdn.lirelle.core.library.model.NotebookColorCount
import app.tfdn.lirelle.core.library.model.NotebookEntriesPage
import app.tfdn.lirelle.core.library.model.NotebookEntry
import app.tfdn.lirelle.core.library.model.NotebookEntryKind
import app.tfdn.lirelle.core.library.model.NotebookFilter
import app.tfdn.lirelle.core.library.model.NotebookOnThisDay
import app.tfdn.lirelle.core.library.model.NotebookOnThisDayYear
import app.tfdn.lirelle.core.library.model.NotebookOriginCount
import app.tfdn.lirelle.core.library.model.NotebookOverview
import app.tfdn.lirelle.core.library.model.NotebookReviewDeck
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlin.time.Instant

/** In-memory [NotebookRepository] for unit and Compose UI tests. */
class FakeNotebookRepository(
    override var supported: Boolean = true,
) : NotebookRepository {

    var overviewValue: NotebookOverview = sampleOverview()
    var entriesValue: NotebookEntriesPage = sampleEntriesPage()
    var booksValue: NotebookBooksPage = sampleBooksPage()
    var reviewValue: NotebookReviewDeck = sampleReviewDeck()
    var onThisDayValue: NotebookOnThisDay = sampleOnThisDay()
    var colorNamesValue: Map<String, String> = sampleColorNames()
    var nextError: ApiError? = null
    var lastFilter: NotebookFilter? = null
    var lastSavedColorNames: Map<String, String>? = null

    override suspend fun overview(filter: NotebookFilter): ApiResult<NotebookOverview> {
        lastFilter = filter
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(overviewValue)
    }

    override suspend fun entries(
        filter: NotebookFilter,
        cursor: String?,
        limit: Int,
    ): ApiResult<NotebookEntriesPage> {
        lastFilter = filter
        nextError?.let { return ApiResult.Failure(it) }
        val filtered = entriesValue.items.filter { it.matches(filter) }
        return ApiResult.Success(entriesValue.copy(items = filtered))
    }

    private fun NotebookEntry.matches(filter: NotebookFilter): Boolean {
        val kindOk = filter.kinds.isEmpty() || kind in filter.kinds
        val bookOk = filter.bookId == null || bookId == filter.bookId
        val colorOk = filter.colors.isEmpty() ||
            (this is NotebookEntry.Highlight && color.uppercase() in filter.colors)
        val starredOk = !filter.starredOnly || (this is NotebookEntry.Highlight && starred)
        val noteOk = !filter.hasNoteOnly || hasNoteContent()
        return kindOk && bookOk && colorOk && starredOk && noteOk
    }

    private fun NotebookEntry.hasNoteContent(): Boolean = when (this) {
        is NotebookEntry.Highlight -> !note.isNullOrBlank()
        is NotebookEntry.Bookmark -> !note.isNullOrBlank()
        is NotebookEntry.Journal, is NotebookEntry.Review -> true
    }

    override suspend fun books(
        query: String,
        cursor: String?,
        limit: Int,
    ): ApiResult<NotebookBooksPage> {
        nextError?.let { return ApiResult.Failure(it) }
        val trimmed = query.trim()
        val items = if (trimmed.isEmpty()) {
            booksValue.items
        } else {
            booksValue.items.filter { it.book.title.contains(trimmed, ignoreCase = true) }
        }
        return ApiResult.Success(booksValue.copy(items = items))
    }

    override suspend fun dailyReview(dateIso: String): ApiResult<NotebookReviewDeck> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(reviewValue)
    }

    override suspend fun shuffleReview(seed: Int, filter: NotebookFilter): ApiResult<NotebookReviewDeck> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(reviewValue.copy(items = reviewValue.items.reversed()))
    }

    override suspend fun onThisDay(dateIso: String, timeZoneId: String): ApiResult<NotebookOnThisDay> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(onThisDayValue)
    }

    override suspend fun annotationColorNames(): ApiResult<Map<String, String>> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(colorNamesValue)
    }

    override suspend fun saveAnnotationColorNames(names: Map<String, String>): ApiResult<Unit> {
        nextError?.let { return ApiResult.Failure(it) }
        val normalized = names.entries
            .mapNotNull { (k, v) -> v.trim().takeIf { it.isNotEmpty() }?.let { k.uppercase() to it } }
            .toMap()
        colorNamesValue = normalized
        lastSavedColorNames = normalized
        return ApiResult.Success(Unit)
    }

    companion object {
        private val SampleTime = Instant.parse("2026-12-14T18:30:00Z")
        private val OlderTime = Instant.parse("2025-12-17T09:15:00Z")
        val ExitBookId = BookId("book-exit")
        val DuneBookId = BookId("book-dune")

        fun sampleBooksMap(): Map<BookId, NotebookBookLabel> = mapOf(
            ExitBookId to NotebookBookLabel(
                id = ExitBookId,
                title = "Exit Strategy",
                author = "Martha Wells",
                hasCover = false,
                coverVersion = null,
                coverAspectRatio = "2/3",
                readFileFormat = "epub",
                hasAudio = false,
            ),
            DuneBookId to NotebookBookLabel(
                id = DuneBookId,
                title = "Dune",
                author = "Frank Herbert",
                hasCover = false,
                coverVersion = null,
                coverAspectRatio = "2/3",
                readFileFormat = "epub",
                hasAudio = true,
            ),
        )

        fun sampleOverview(): NotebookOverview = NotebookOverview(
            total = 4,
            highlights = 2,
            journal = 1,
            bookmarks = 0,
            reviews = 1,
            starred = 1,
            withNotes = 3,
            approximate = 0,
            books = 2,
            colors = listOf(
                NotebookColorCount("#FACC15", 1),
                NotebookColorCount("#38BDF8", 1),
            ),
            origins = listOf(NotebookOriginCount("kobo", 2)),
        )

        fun sampleEntriesPage(): NotebookEntriesPage = NotebookEntriesPage(
            items = listOf(
                NotebookEntry.Highlight(
                    key = "highlight:1",
                    bookId = ExitBookId,
                    createdAt = SampleTime,
                    updatedAt = SampleTime,
                    text = "I didn't want to be human, I just wanted to have a choice.",
                    color = "#FACC15",
                    style = "highlight",
                    note = "Core theme of the series.",
                    chapterTitle = "Chapter 6",
                    origin = "kobo",
                    starred = true,
                ),
                NotebookEntry.Journal(
                    key = "journal:2",
                    bookId = DuneBookId,
                    createdAt = SampleTime,
                    updatedAt = SampleTime,
                    body = "Political tension around Spice feels sharper on a reread.",
                    quote = null,
                    chapterTitle = "Book I",
                    positionPercent = 42.0,
                    positionSeconds = null,
                ),
                NotebookEntry.Highlight(
                    key = "highlight:3",
                    bookId = DuneBookId,
                    createdAt = OlderTime,
                    updatedAt = OlderTime,
                    text = "Fear is the mind-killer.",
                    color = "#38BDF8",
                    style = "highlight",
                    note = null,
                    chapterTitle = "Chapter 1",
                    origin = "web",
                    starred = false,
                ),
                NotebookEntry.Review(
                    key = "review:4",
                    bookId = DuneBookId,
                    createdAt = OlderTime,
                    updatedAt = OlderTime,
                    body = "A timeless sci-fi classic.",
                    rating = 5.0,
                ),
            ),
            books = sampleBooksMap(),
            nextCursor = null,
        )

        fun sampleBooksPage(): NotebookBooksPage {
            val map = sampleBooksMap()
            return NotebookBooksPage(
                items = listOf(
                    NotebookBookRow(
                        book = map.getValue(ExitBookId),
                        highlights = 1,
                        journal = 0,
                        bookmarks = 0,
                        hasReview = false,
                        colors = listOf(NotebookColorCount("#FACC15", 1)),
                        lastActivityAt = SampleTime,
                        latest = sampleEntriesPage().items.first(),
                    ),
                    NotebookBookRow(
                        book = map.getValue(DuneBookId),
                        highlights = 1,
                        journal = 1,
                        bookmarks = 0,
                        hasReview = true,
                        colors = listOf(NotebookColorCount("#38BDF8", 1)),
                        lastActivityAt = SampleTime,
                        latest = sampleEntriesPage().items[1],
                    ),
                ),
                nextCursor = null,
            )
        }

        fun sampleReviewDeck(): NotebookReviewDeck = NotebookReviewDeck(
            items = sampleEntriesPage().items.filterIsInstance<NotebookEntry.Highlight>(),
            books = sampleBooksMap(),
        )

        fun sampleOnThisDay(): NotebookOnThisDay = NotebookOnThisDay(
            date = "2026-12-17",
            years = listOf(
                NotebookOnThisDayYear(
                    year = 2025,
                    items = listOf(sampleEntriesPage().items[2]),
                ),
            ),
            books = sampleBooksMap(),
        )

        fun sampleColorNames(): Map<String, String> = mapOf(
            "#FACC15" to "Quotes",
            "#38BDF8" to "Ideas",
        )
    }
}
