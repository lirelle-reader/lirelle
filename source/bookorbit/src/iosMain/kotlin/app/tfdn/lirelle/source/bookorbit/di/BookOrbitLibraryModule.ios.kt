package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.library.AchievementsApi
import app.tfdn.lirelle.source.bookorbit.library.BookJournalApi
import app.tfdn.lirelle.source.bookorbit.library.DefaultAchievementsRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultBookJournalRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultLibraryRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultNotebookRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultReaderRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultTtsRepository
import app.tfdn.lirelle.source.bookorbit.library.LibraryApi
import app.tfdn.lirelle.source.bookorbit.library.NotebookApi
import app.tfdn.lirelle.source.bookorbit.library.ReaderApi
import app.tfdn.lirelle.source.bookorbit.library.TtsApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

/** iOS profile-scoped BookOrbit library, reader, journal, TTS, achievements, notebook, and capabilities bindings. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object BookOrbitLibraryModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun libraryRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
        features: ServerFeatures,
        @SourceOf(ServerKind.BookOrbit) audio: AudioRepository,
    ): LibraryRepository = DefaultLibraryRepository(
        api = ApiProvider(clients.standard, create = ::LibraryApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
        audio = audio,
        cawpileRatingsEnabled = { session.session.value.user.cawpileRatings },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun readerRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): ReaderRepository = DefaultReaderRepository(
        api = ApiProvider(clients.longTransfer, create = ::ReaderApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
        cawpileRatingsEnabled = { session.session.value.user.cawpileRatings },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun bookJournalRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): BookJournalRepository = DefaultBookJournalRepository(
        api = ApiProvider(clients.standard, create = ::BookJournalApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun ttsRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): TtsRepository = DefaultTtsRepository(
        api = ApiProvider(clients.longTransfer, create = ::TtsApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun achievementsRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): AchievementsRepository = DefaultAchievementsRepository(
        api = ApiProvider(clients.standard, create = ::AchievementsApi),
        errors = ErrorMapper(json),
        features = features,
        json = json,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun notebookRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): NotebookRepository = DefaultNotebookRepository(
        api = ApiProvider(clients.standard, create = ::NotebookApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    @Provides
    @SourceOf(ServerKind.BookOrbit)
    fun capabilities(): SourceCapabilities = SourceCapabilities.Everything
}
