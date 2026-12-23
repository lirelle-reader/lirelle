package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.history.ReadingStatsRepository
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.history.BookOrbitHistoryRepository
import app.tfdn.lirelle.source.bookorbit.history.DefaultReadingStatsRepository
import app.tfdn.lirelle.source.bookorbit.history.HistoryApi
import app.tfdn.lirelle.source.bookorbit.history.ReadingStatsApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** The reading history as the open profile's BookOrbit server keeps it. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object BookOrbitHistoryModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun historyRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
        cache: ReadRecordCache,
    ): HistoryRepository = BookOrbitHistoryRepository(
        api = ApiProvider(client, json, create = ::HistoryApi),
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
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): ReadingStatsRepository = DefaultReadingStatsRepository(
        api = ApiProvider(client, json, create = ::ReadingStatsApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
    )
}
