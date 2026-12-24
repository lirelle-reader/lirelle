package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.network.di.LongTransferOf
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
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * What the open profile's BookOrbit server says of its books, asked as its account: made with the profile, and
 * gone with it. And what it can do, the same for every BookOrbit server.
 *
 * Each repository asks the profile's own server, never that of "whoever is signed in": a call that ends after
 * its profile closed has asked no other server.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object BookOrbitLibraryModule {

    internal fun readerApi(
        client: OkHttpClient,
        json: Json,
        patience: Interceptor,
    ): ApiProvider<ReaderApi> =
        ApiProvider(client.newBuilder().addInterceptor(patience).build(), json, create = ::ReaderApi)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun libraryRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
        features: ServerFeatures,
        @SourceOf(ServerKind.BookOrbit) audio: AudioRepository,
    ): LibraryRepository =
        DefaultLibraryRepository(
            api = ApiProvider(client, json, create = ::LibraryApi),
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
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        @LongTransferOf(ServerKind.BookOrbit) patience: Interceptor,
        features: ServerFeatures,
        session: ProfileSession,
    ): ReaderRepository = DefaultReaderRepository(
        api = ApiProvider(client.newBuilder().addInterceptor(patience).build(), json, create = ::ReaderApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
        cawpileRatingsEnabled = { session.session.value.user.cawpileRatings },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun bookJournalRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): BookJournalRepository = DefaultBookJournalRepository(
        api = ApiProvider(client, json, create = ::BookJournalApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun ttsRepository(
        @AuthenticatedClient client: OkHttpClient,
        @LongTransferOf(ServerKind.BookOrbit) patience: Interceptor,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): TtsRepository = DefaultTtsRepository(
        api = ApiProvider(
            client.newBuilder().addInterceptor(patience).build(),
            json,
            create = ::TtsApi,
        ),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun achievementsRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): AchievementsRepository = DefaultAchievementsRepository(
        api = ApiProvider(client, json, create = ::AchievementsApi),
        errors = ErrorMapper(json),
        features = features,
        json = json,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun notebookRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): NotebookRepository = DefaultNotebookRepository(
        api = ApiProvider(client, json, create = ::NotebookApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    /** BookOrbit can do everything the app shows. */
    @Provides
    @SourceOf(ServerKind.BookOrbit)
    fun capabilities(): SourceCapabilities = SourceCapabilities.Everything
}
