package app.tfdn.lirelle.feature.library

import app.tfdn.lirelle.core.downloads.engine.OfferedFormat
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.LibraryStart
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.model.BookSort
import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.HomeRowKind
import app.tfdn.lirelle.core.library.model.SearchKind
import app.tfdn.lirelle.core.library.model.ShelfKind
import app.tfdn.lirelle.core.library.model.StatusFilter
import app.tfdn.lirelle.feature.library.books.BookListChoices
import app.tfdn.lirelle.feature.library.series.SeriesBookOffer
import app.tfdn.lirelle.feature.library.series.seriesPlan
import app.tfdn.lirelle.feature.library.series.seriesToggled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeatureLibraryKmpTest {

    @Test
    fun libraryTabsAndStartTabRespectCapabilities() {
        val minimal = BaseCapabilities.copy(
            libraryBooks = false,
            authors = false,
            shelfKinds = emptySet(),
            libraryStart = LibraryStart.Books,
        )
        assertEquals(listOf(LibraryTab.Series), minimal.libraryTabs())
        assertEquals(LibraryTab.Series, minimal.libraryStartTab())

        val full = BaseCapabilities.copy(
            libraryBooks = true,
            authors = true,
            shelfKinds = setOf(ShelfKind.Collection),
            libraryStart = LibraryStart.Books,
        )
        assertEquals(LibraryTab.entries, full.libraryTabs())
        assertEquals(LibraryTab.Books, full.libraryStartTab())
    }

    @Test
    fun bookListChoicesFiltersByCapabilitiesInMenuOrder() {
        val capabilities = BaseCapabilities.copy(
            bookSorts = setOf(BookSort.Published, BookSort.Title),
            formatFilters = setOf(FormatFilter.Comics, FormatFilter.Epub),
            statusFilters = setOf(StatusFilter.Read),
            readAlong = false,
        )
        val choices = BookListChoices.of(capabilities)
        assertEquals(listOf(BookSort.Title, BookSort.Published), choices.sorts)
        assertEquals(listOf(FormatFilter.Epub, FormatFilter.Comics), choices.formats)
        assertEquals(listOf(StatusFilter.Read), choices.statuses)
        assertFalse(choices.readAlong)
    }

    @Test
    fun seriesPlanSkipsFinishedAndLocksTextWhenNarrationSelected() {
        val sharedFile = FileId("shared")
        val offers = listOf(
            SeriesBookOffer(
                bookId = BookId("1"),
                finished = true,
                offered = listOf(
                    OfferedFormat(
                        format = DownloadFormat.Text,
                        fileId = FileId("f1"),
                        estimatedBytes = 1_000,
                        textName = TextName.Cbz,
                    ),
                ),
                kept = emptySet(),
            ),
            SeriesBookOffer(
                bookId = BookId("2"),
                finished = false,
                offered = listOf(
                    OfferedFormat(DownloadFormat.Text, fileId = sharedFile, estimatedBytes = 2_000),
                    OfferedFormat(DownloadFormat.Narration, fileId = sharedFile, estimatedBytes = 5_000),
                ),
                kept = emptySet(),
            ),
        )

        val plan = seriesPlan(offers, checked = setOf(DownloadFormat.Narration), skipFinished = true)
        assertEquals(1, plan.finishedSkipped)
        assertEquals(1, plan.books)
        assertEquals(5_000L, plan.bytes)
        val textRow = plan.rows.first { it.format == DownloadFormat.Text }
        assertTrue(textRow.checked)
        assertTrue(textRow.locked)

        assertEquals(
            setOf(DownloadFormat.Text),
            emptySet<DownloadFormat>().seriesToggled(DownloadFormat.Text, locked = false),
        )
    }

    companion object {
        private val BaseCapabilities = SourceCapabilities(
            audiobooks = true,
            readAlong = true,
            annotations = true,
            audioBookmarks = true,
            ratings = true,
            readingSessions = true,
            genres = true,
            authors = true,
            history = true,
            homeRows = HomeRowKind.entries.toSet(),
            shelfKinds = ShelfKind.entries.toSet(),
            searchKinds = SearchKind.entries.toSet(),
            bookSorts = BookSort.entries.toSet(),
            statusFilters = StatusFilter.entries.toSet(),
            formatFilters = FormatFilter.entries.toSet(),
            libraryStart = LibraryStart.Books,
            libraryBooks = true,
        )
    }
}
