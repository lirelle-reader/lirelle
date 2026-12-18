package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.RelatedBook
import app.tfdn.lirelle.core.library.model.RelatedBooks
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsManifests

/**
 * A book's page, asked of [server] (spec §5): the book's whole item (`GET api/items/:id?expanded=1`) in its library,
 * the account's reading of it from its [progress], and the other books of its series. The libraries, for the name
 * and the shape of the covers, come from what the profile keeps ([whole]). What the account may not see (403) is not
 * found, as what is not there.
 */
internal class AbsBookPages(
    private val server: AbsProfileServer,
    private val progress: AbsProgress,
    private val whole: AbsWholeLibrary,
    private val manifests: AbsManifests,
) {

    /**
     * The book's page. Its primary ebook and its audio files are listed, and the manifest read from the item is
     * kept, so that the player's state read right after the page needs no second reading of the item. The item is
     * read with the [manifests]: the player asks the page, the manifest and the state at the same time, and they
     * share one reading.
     */
    suspend fun book(bookId: BookId): ApiResult<BookDetail> {
        val id = bookId.absId ?: return NotFound
        return server.call { remote ->
            val item = manifests.item(remote, id)
            val readings = progress.readings()
            val libraries = whole.libraries(remote, refresh = null)
            val libraryName = libraries.firstOrNull { it.id == item.libraryId }?.name.orEmpty()
            remote.books.detail(item, readings, libraryName)
        }
    }

    /**
     * The account's reading of the book: how far it is, as its Read side shows it ([AbsReading.percentOf]: the
     * ebook's for a book whose ebook Lirelle reads), and when it last moved. Which the book is is asked of its item
     * only when its audio has moved, the one case where the ebook's and the furthest can differ; the item is read
     * with the [manifests], with the page asking it at the same time. Audiobookshelf's one record has one date for
     * reading and listening, and Lirelle reads no sessions of it.
     */
    suspend fun bookReading(bookId: BookId): ApiResult<BookReading> {
        val id = bookId.absId ?: return NotFound
        return server.call { remote ->
            val reading = progress.readings().of(id)
            val percent = when {
                reading == null -> null
                !reading.listened -> reading.percent
                else -> reading.percentOf(manifests.item(remote, id))
            }
            BookReading(
                progressPercent = percent,
                lastReadAt = reading?.lastUpdate,
                totalSeconds = 0,
                sessionCount = 0,
            )
        }
    }

    /**
     * The other books of the book's first series, in their places, the book left out; none for a book of no series.
     * A failure leaves them out, and the page is shown without them.
     */
    suspend fun relatedBooks(bookId: BookId): RelatedBooks {
        val id = bookId.absId ?: return RelatedBooks()
        val inSeries = server.orNull { remote ->
            val item = remote.api.item(id)
            val series = item.media.metadata.series.firstOrNull()
            val libraryId = item.libraryId
            if (series == null || libraryId == null) return@orNull emptyList()
            val items = remote.api.groupItems(libraryId, seriesFilter(series.id), limit = 0, page = 0, BySequence)
                .results
            val readings = progress.readings()
            items.filter { it.id != id }.map { remote.books.summary(it, readings) }.map { book ->
                RelatedBook(
                    id = book.id,
                    title = book.title,
                    authors = book.authors,
                    coverUrl = book.coverUrl,
                    coverShape = book.coverShape,
                    seriesIndex = book.series?.index,
                    readState = book.readState,
                )
            }
        }
        return RelatedBooks(inSeries = inSeries.orEmpty())
    }
}
