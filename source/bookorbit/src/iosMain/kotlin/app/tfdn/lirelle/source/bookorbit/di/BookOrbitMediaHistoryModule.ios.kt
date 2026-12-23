package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.history.ReadingStatsRepository
import app.tfdn.lirelle.core.library.AudioBookmarkRepository
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.MarksRepository
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.history.BookOrbitHistoryRepository
import app.tfdn.lirelle.source.bookorbit.history.DefaultReadingStatsRepository
import app.tfdn.lirelle.source.bookorbit.history.HistoryApi
import app.tfdn.lirelle.source.bookorbit.history.ReadingStatsApi
import app.tfdn.lirelle.source.bookorbit.library.AudioApi
import app.tfdn.lirelle.source.bookorbit.library.AudioBookmarkApi
import app.tfdn.lirelle.source.bookorbit.library.DefaultAudioBookmarkRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultAudioRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultMarksRepository
import app.tfdn.lirelle.source.bookorbit.library.DefaultReadAlongRepository
import app.tfdn.lirelle.source.bookorbit.library.MarksApi
import app.tfdn.lirelle.source.bookorbit.library.ReadAlongApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

/** iOS profile-scoped BookOrbit audio, marks, read-along, history, and reading stats bindings. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object BookOrbitMediaHistoryModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun audioRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
    ): AudioRepository = DefaultAudioRepository(
        api = ApiProvider(clients.standard, create = ::AudioApi),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
        json = json,
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun audioBookmarkRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
    ): AudioBookmarkRepository = DefaultAudioBookmarkRepository(
        api = ApiProvider(clients.standard, create = ::AudioBookmarkApi),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun marksRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): MarksRepository = DefaultMarksRepository(
        api = ApiProvider(clients.standard, create = ::MarksApi),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
        features = features,
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun readAlongRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
    ): ReadAlongRepository = DefaultReadAlongRepository(
        api = ApiProvider(clients.longTransfer, create = ::ReadAlongApi),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun historyRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
        cache: ReadRecordCache,
    ): HistoryRepository = BookOrbitHistoryRepository(
        api = ApiProvider(clients.standard, create = ::HistoryApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
        cache = cache,
        cawpileRatingsEnabled = { session.session.value.user.cawpileRatings },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun readingStatsRepository(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): ReadingStatsRepository = DefaultReadingStatsRepository(
        api = ApiProvider(clients.standard, create = ::ReadingStatsApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
    )
}
