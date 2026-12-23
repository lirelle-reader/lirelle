package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.NoOpReadingStatsRepository
import app.tfdn.lirelle.core.history.ReadingStatsRepository
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.AudioBookmarkRepository
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.MarksRepository
import app.tfdn.lirelle.core.library.NoOpAchievementsRepository
import app.tfdn.lirelle.core.library.NoOpBookJournalRepository
import app.tfdn.lirelle.core.library.NoOpNotebookRepository
import app.tfdn.lirelle.core.library.NoOpTtsRepository
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.AuthRepository
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.core.network.SilentProfileRefresher
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.network.SourceTokenRenewer
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ProfileRefreshLocks
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.watch.UnsupportedWatchBridge
import app.tfdn.lirelle.core.watch.WatchBridge
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

internal fun <T> ProfileSession.chosen(
    bookOrbit: () -> T,
    komga: () -> T,
    kavita: () -> T,
    audiobookshelf: () -> T,
): T = when (kind) {
    ServerKind.BookOrbit -> bookOrbit()
    ServerKind.Komga -> komga()
    ServerKind.Kavita -> kavita()
    ServerKind.Audiobookshelf -> audiobookshelf()
}

/** Each kind's probe, in the order the kinds are asked of an address. */
class IosKindProbes(val inOrder: List<Pair<ServerKind, ServerProbe>>)

/** Each kind's sign-in. */
class IosKindSignIns(val byKind: Map<ServerKind, SourceSignIn>)

@BindingContainer
@ContributesTo(AppScope::class)
object IosChosenSignInModule {

    @Provides
    fun probes(
        @SourceOf(ServerKind.BookOrbit) bookOrbit: ServerProbe,
        @SourceOf(ServerKind.Komga) komga: ServerProbe,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: ServerProbe,
        @SourceOf(ServerKind.Kavita) kavita: ServerProbe,
    ): IosKindProbes = IosKindProbes(
        listOf(
            ServerKind.BookOrbit to bookOrbit,
            ServerKind.Komga to komga,
            ServerKind.Audiobookshelf to audiobookshelf,
            ServerKind.Kavita to kavita,
        ),
    )

    @Provides
    fun signIns(
        @SourceOf(ServerKind.BookOrbit) bookOrbit: SourceSignIn,
        @SourceOf(ServerKind.Komga) komga: SourceSignIn,
        @SourceOf(ServerKind.Kavita) kavita: SourceSignIn,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: SourceSignIn,
    ): IosKindSignIns = IosKindSignIns(
        mapOf(
            ServerKind.BookOrbit to bookOrbit,
            ServerKind.Komga to komga,
            ServerKind.Kavita to kavita,
            ServerKind.Audiobookshelf to audiobookshelf,
        ),
    )

    @Provides
    @SingleIn(AppScope::class)
    fun auth(store: SessionStore, probes: IosKindProbes, signIns: IosKindSignIns): AuthRepository =
        IosAuthByKind(store, probes = probes.inOrder, signIns = signIns.byKind)

    @Provides
    @SingleIn(AppScope::class)
    fun silentProfileRefresher(
        store: ProfileStore,
        locks: ProfileRefreshLocks,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: SourceTokenRenewer,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: SourceTokenRenewer,
    ): SilentProfileRefresher = SilentProfileRefresher(
        store = store,
        locks = locks,
        renewers = mapOf(
            ServerKind.BookOrbit to bookOrbit,
            ServerKind.Audiobookshelf to audiobookshelf,
        ),
    )
}

/** Provides [UnsupportedWatchBridge] to ViewModels on iOS so Wear OS UI stays hidden until #304. */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object IosWatchViewModelBridge {
    @Provides
    fun watchBridge(): WatchBridge = UnsupportedWatchBridge
}

@Suppress("TooManyFunctions") // Metro binding container binding each source-specific repository.
@BindingContainer
@ContributesTo(ProfileScope::class)
object IosChosenLibraryModule {
    @Provides
    fun watchBridge(): WatchBridge = UnsupportedWatchBridge

    @Provides
    fun library(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> LibraryRepository,
        @SourceOf(ServerKind.Komga) komga: () -> LibraryRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> LibraryRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> LibraryRepository,
    ): LibraryRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun reader(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> ReaderRepository,
        @SourceOf(ServerKind.Komga) komga: () -> ReaderRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> ReaderRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> ReaderRepository,
    ): ReaderRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun bookJournal(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> BookJournalRepository,
    ): BookJournalRepository = when (session.kind) {
        ServerKind.BookOrbit -> bookOrbit()
        else -> NoOpBookJournalRepository
    }

    @Provides
    fun tts(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> TtsRepository,
    ): TtsRepository = when (session.kind) {
        ServerKind.BookOrbit -> bookOrbit()
        else -> NoOpTtsRepository
    }

    @Provides
    fun audio(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> AudioRepository,
        @SourceOf(ServerKind.Komga) komga: () -> AudioRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> AudioRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> AudioRepository,
    ): AudioRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun audioBookmarks(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> AudioBookmarkRepository,
        @SourceOf(ServerKind.Komga) komga: () -> AudioBookmarkRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> AudioBookmarkRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> AudioBookmarkRepository,
    ): AudioBookmarkRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun marks(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> MarksRepository,
        @SourceOf(ServerKind.Komga) komga: () -> MarksRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> MarksRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> MarksRepository,
    ): MarksRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun readAlong(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> ReadAlongRepository,
        @SourceOf(ServerKind.Komga) komga: () -> ReadAlongRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> ReadAlongRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> ReadAlongRepository,
    ): ReadAlongRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun history(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> HistoryRepository,
        @SourceOf(ServerKind.Komga) komga: () -> HistoryRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> HistoryRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> HistoryRepository,
    ): HistoryRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun readingStats(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> ReadingStatsRepository,
    ): ReadingStatsRepository = when (session.kind) {
        ServerKind.BookOrbit -> bookOrbit()
        else -> NoOpReadingStatsRepository
    }

    @Provides
    fun achievements(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> AchievementsRepository,
    ): AchievementsRepository = when (session.kind) {
        ServerKind.BookOrbit -> bookOrbit()
        else -> NoOpAchievementsRepository
    }

    @Provides
    fun notebook(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> NotebookRepository,
    ): NotebookRepository = when (session.kind) {
        ServerKind.BookOrbit -> bookOrbit()
        else -> NoOpNotebookRepository
    }

    @Provides
    fun capabilities(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> SourceCapabilities,
        @SourceOf(ServerKind.Komga) komga: () -> SourceCapabilities,
        @SourceOf(ServerKind.Kavita) kavita: () -> SourceCapabilities,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> SourceCapabilities,
    ): SourceCapabilities = session.chosen(bookOrbit, komga, kavita, audiobookshelf)
}

@BindingContainer
@ContributesTo(ProfileScope::class)
object IosChosenConnectionModule {

    @Provides
    fun pages(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> PageSource,
        @SourceOf(ServerKind.Komga) komga: () -> PageSource,
        @SourceOf(ServerKind.Kavita) kavita: () -> PageSource,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> PageSource,
    ): PageSource = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun downloadLocations(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> DownloadLocations,
        @SourceOf(ServerKind.Komga) komga: () -> DownloadLocations,
        @SourceOf(ServerKind.Kavita) kavita: () -> DownloadLocations,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> DownloadLocations,
    ): DownloadLocations = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun account(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> AccountRepository,
        @SourceOf(ServerKind.Komga) komga: () -> AccountRepository,
        @SourceOf(ServerKind.Kavita) kavita: () -> AccountRepository,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> AccountRepository,
    ): AccountRepository = session.chosen(bookOrbit, komga, kavita, audiobookshelf)

    @Provides
    fun authorizer(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> IosSessionAuthorizer,
        @SourceOf(ServerKind.Komga) komga: () -> IosSessionAuthorizer,
        @SourceOf(ServerKind.Kavita) kavita: () -> IosSessionAuthorizer,
        @SourceOf(ServerKind.Audiobookshelf) audiobookshelf: () -> IosSessionAuthorizer,
    ): IosSessionAuthorizer = session.chosen(bookOrbit, komga, kavita, audiobookshelf)
}
