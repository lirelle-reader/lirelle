package app.tfdn.lirelle.source.audiobookshelf.di

import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.library.AudioBookmarkRepository
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.LibraryStart
import app.tfdn.lirelle.core.library.MarksRepository
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.model.BookSort
import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.HomeRowKind
import app.tfdn.lirelle.core.library.model.SearchKind
import app.tfdn.lirelle.core.library.model.ShelfKind
import app.tfdn.lirelle.core.library.model.StatusFilter
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.audiobookshelf.history.AbsHistory
import app.tfdn.lirelle.source.audiobookshelf.library.AbsLibrary
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProfileServer
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.library.AbsWholeLibrary
import app.tfdn.lirelle.source.audiobookshelf.library.EmptyAbsMarks
import app.tfdn.lirelle.source.audiobookshelf.library.EmptyAbsReadAlong
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsAudio
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsBookmarks
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsDevice
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsManifests
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookFileApi
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookSightStore
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsReader
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * What Audiobookshelf can do, the same for every Audiobookshelf server (spec 2026-11-28-067, §9): it can be browsed.
 * Genres, authors, Home's Continue, Up next and Recently added, its collections and playlists, Search's books, series
 * and authors, the Books list's sorts (Audiobookshelf sorts by series only within one) and its filters of status and
 * format. Its Library opens on its books and always shows one library, as Audiobookshelf lists nothing across its
 * libraries: its selector offers no "All".
 *
 * It can be listened to (spec 2026-11-28-068, §2): audiobooks, their bookmarks, which have a title and no note, the
 * reading sessions (the listening sittings; an ebook's reading sessions are accepted and dropped, the server keeps no
 * trace of reading) and the History of finished books. Read-along and ratings stay off for good: Audiobookshelf
 * aligns no narration with a book's text, and rates nothing.
 *
 * It can be read (spec 2026-11-29-069): an item's primary ebook, EPUB, MOBI and AZW3 in the book reader, PDF in the
 * page reader; a comic is not read. The annotations stay off: Audiobookshelf keeps no highlight, note nor bookmark of
 * an ebook.
 */
private val AbsCapabilities = SourceCapabilities(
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
    libraryAlwaysChosen = true,
    audioBookmarkNotes = false,
)

/**
 * What the open profile's Audiobookshelf server says of its books, its readings, its listenings and its history —
 * its library, its audiobooks, their bookmarks, its ebooks' reader and the History of finished books from its
 * server; the marks stay empty (Audiobookshelf keeps none of an ebook), the read-along for good — and what it can do,
 * the same for every Audiobookshelf server. Made with the profile, and gone with it.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AbsLibraryModule {

    /** The library, from the profile's way to its server, its progress and what it keeps ([AbsLibraryStateModule]). */
    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun library(
        server: AbsProfileServer,
        progress: AbsProgress,
        whole: AbsWholeLibrary,
        manifests: AbsManifests,
    ): LibraryRepository = AbsLibrary(server, progress, whole, manifests)

    /**
     * The reader of the profile's ebooks, from its way to its server, the account's progress, what the profile keeps
     * of its ebooks' places and the ebooks' files on its client for long transfers.
     */
    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun reader(
        server: AbsProfileServer,
        progress: AbsProgress,
        sights: AbsEbookSightStore,
        files: AbsEbookFileApi,
    ): ReaderRepository = AbsReader(server, progress, sights, files)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun audio(
        server: AbsProfileServer,
        progress: AbsProgress,
        manifests: AbsManifests,
        device: AbsDevice,
    ): AudioRepository = AbsAudio(server, progress, manifests, device)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun audioBookmarks(
        server: AbsProfileServer,
        manifests: AbsManifests,
    ): AudioBookmarkRepository = AbsBookmarks(server, manifests)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun marks(): MarksRepository = EmptyAbsMarks()

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun readAlong(): ReadAlongRepository = EmptyAbsReadAlong()

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun history(server: AbsProfileServer, cache: ReadRecordCache): HistoryRepository = AbsHistory(server, cache)

    /** Audiobookshelf's column of the table. */
    @Provides
    @SourceOf(ServerKind.Audiobookshelf)
    fun capabilities(): SourceCapabilities = AbsCapabilities
}
