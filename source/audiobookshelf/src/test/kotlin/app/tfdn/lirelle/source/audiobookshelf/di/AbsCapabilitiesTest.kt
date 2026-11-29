package app.tfdn.lirelle.source.audiobookshelf.di

import app.tfdn.lirelle.core.library.LibraryStart
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.model.BookSort
import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.HomeRowKind
import app.tfdn.lirelle.core.library.model.SearchKind
import app.tfdn.lirelle.core.library.model.ShelfKind
import app.tfdn.lirelle.core.library.model.StatusFilter
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * What Audiobookshelf can do once its profile can be browsed (spec 067, §9) and listened to (spec 068, §2): genres,
 * authors, Home's rows, its collections and playlists, Search, the Books list's sorts and filters, a Library that
 * opens on its books and always shows one library; audiobooks, their bookmarks without a note, the reading sessions
 * and the History. Read-along and ratings stay off for good (Audiobookshelf has neither), and so do the
 * annotations: it keeps none of an ebook (spec 069, §5).
 */
class AbsCapabilitiesTest {

    @Test
    fun `Audiobookshelf declares what specs 067, 068 and 069 turn on, and no annotations`() {
        assertThat(AbsLibraryModule.capabilities()).isEqualTo(
            SourceCapabilities(
                audiobooks = true,
                readAlong = false,
                annotations = false,
                audioBookmarks = true,
                ratings = false,
                readingSessions = true,
                genres = true,
                authors = true,
                history = true,
                homeRows = setOf(HomeRowKind.Continue, HomeRowKind.UpNext, HomeRowKind.RecentlyAdded),
                shelfKinds = setOf(ShelfKind.Collection, ShelfKind.Playlist),
                searchKinds = setOf(SearchKind.Books, SearchKind.Series, SearchKind.Authors),
                bookSorts = setOf(BookSort.Added, BookSort.Title, BookSort.Author, BookSort.Published),
                statusFilters = setOf(StatusFilter.Unread, StatusFilter.Reading, StatusFilter.Read),
                formatFilters = setOf(FormatFilter.Audio, FormatFilter.Epub, FormatFilter.Pdf, FormatFilter.Comics),
                libraryStart = LibraryStart.Books,
                libraryBooks = true,
                seriesCounts = true,
                downloadToRead = false,
                libraryAlwaysChosen = true,
                audioBookmarkNotes = false,
            ),
        )
    }
}
