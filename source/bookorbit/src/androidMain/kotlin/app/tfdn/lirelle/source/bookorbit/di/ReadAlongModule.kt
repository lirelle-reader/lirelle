package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.network.di.LongTransferOf
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.library.DefaultReadAlongRepository
import app.tfdn.lirelle.source.bookorbit.library.ReadAlongApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * The read-along maps of the open profile's server. A map is a long transfer: the server builds it on its first
 * request, and it weighs several megabytes for a long book.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object ReadAlongModule {

    internal fun readAlongApi(
        client: OkHttpClient,
        json: Json,
        patience: Interceptor,
    ): ApiProvider<ReadAlongApi> =
        ApiProvider(client.newBuilder().addInterceptor(patience).build(), json, create = ::ReadAlongApi)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun readAlongRepository(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        @LongTransferOf(ServerKind.BookOrbit) patience: Interceptor,
        session: ProfileSession,
    ): ReadAlongRepository = DefaultReadAlongRepository(
        api = readAlongApi(client, json, patience),
        errors = ErrorMapper(json),
        serverUrl = { session.session.value.serverUrl },
    )
}
