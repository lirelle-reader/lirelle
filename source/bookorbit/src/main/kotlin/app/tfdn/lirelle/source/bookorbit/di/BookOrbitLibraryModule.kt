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
import app.tfdn.lirelle.core.session.profile.ProfileComponent
import app.tfdn.lirelle.core.session.profile.ProfileScoped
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
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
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
@Module
@InstallIn(ProfileComponent::class)
@Suppress("TooManyFunctions") // Hilt provider module for BookOrbit library repositories.
internal object BookOrbitLibraryModule {

    @Provides
    @ProfileScoped
    fun libraryApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ApiProvider<LibraryApi> = ApiProvider(client, json, LibraryApi::class.java)

    @Provides
    @ProfileScoped
    @SourceOf(ServerKind.BookOrbit)
    fun libraryRepository(
        api: ApiProvider<LibraryApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
        features: ServerFeatures,
        @SourceOf(ServerKind.BookOrbit) audio: AudioRepository,
    ): LibraryRepository =
        DefaultLibraryRepository(
            api = api,
            errors = ErrorMapper(json),
            features = features,
            serverUrl = { session.session.value.serverUrl },
            audio = audio,
        )

    @Provides
    @ProfileScoped
    fun readerApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        @LongTransferOf(ServerKind.BookOrbit) patience: Interceptor,
    ): ApiProvider<ReaderApi> =
        ApiProvider(client.newBuilder().addInterceptor(patience).build(), json, ReaderApi::class.java)

    @Provides
    @ProfileScoped
    @SourceOf(ServerKind.BookOrbit)
    fun readerRepository(
        api: ApiProvider<ReaderApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): ReaderRepository = DefaultReaderRepository(
        api = api,
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
    )

    @Provides
    @ProfileScoped
    fun bookJournalApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ApiProvider<BookJournalApi> = ApiProvider(client, json, BookJournalApi::class.java)

    @Provides
    @ProfileScoped
    @SourceOf(ServerKind.BookOrbit)
    fun bookJournalRepository(
        api: ApiProvider<BookJournalApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): BookJournalRepository = DefaultBookJournalRepository(
        api = api,
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
    )

    @Provides
    @ProfileScoped
    fun ttsApi(
        @AuthenticatedClient client: OkHttpClient,
        @LongTransferOf(ServerKind.BookOrbit) patience: Interceptor,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ApiProvider<TtsApi> = ApiProvider(
        client.newBuilder().addInterceptor(patience).build(),
        json,
        TtsApi::class.java,
    )

    @Provides
    @ProfileScoped
    @SourceOf(ServerKind.BookOrbit)
    fun ttsRepository(
        api: ApiProvider<TtsApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): TtsRepository = DefaultTtsRepository(
        api = api,
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    @Provides
    @ProfileScoped
    fun achievementsApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ApiProvider<AchievementsApi> = ApiProvider(client, json, AchievementsApi::class.java)

    @Provides
    @ProfileScoped
    @SourceOf(ServerKind.BookOrbit)
    fun achievementsRepository(
        api: ApiProvider<AchievementsApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): AchievementsRepository = DefaultAchievementsRepository(
        api = api,
        errors = ErrorMapper(json),
        features = features,
        json = json,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    @Provides
    @ProfileScoped
    fun notebookApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ApiProvider<NotebookApi> = ApiProvider(client, json, NotebookApi::class.java)

    @Provides
    @ProfileScoped
    @SourceOf(ServerKind.BookOrbit)
    fun notebookRepository(
        api: ApiProvider<NotebookApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): NotebookRepository = DefaultNotebookRepository(
        api = api,
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl.takeIf { session.open } },
    )

    /** BookOrbit can do everything the app shows. */
    @Provides
    @SourceOf(ServerKind.BookOrbit)
    fun capabilities(): SourceCapabilities = SourceCapabilities.Everything
}
