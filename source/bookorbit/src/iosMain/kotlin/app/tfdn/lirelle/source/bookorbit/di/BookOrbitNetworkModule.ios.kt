package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.network.SourceTokenRenewer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.PendingOidcStore
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.network.ApiJson
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitProbe
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitSignIn
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitTokenRenewer
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.PublicApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

private const val SilentRefreshCallTimeoutMs = 8_000L

/** iOS app-scoped BookOrbit bindings: JSON configuration, public API, server probe, and sign-in. */
@BindingContainer
@ContributesTo(AppScope::class)
object BookOrbitNetworkModule {

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun json(): Json = ApiJson

    @Provides
    @SingleIn(AppScope::class)
    fun publicApi(
        agent: UserAgent,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ApiProvider<PublicApi> = ApiProvider(
        httpClient = newIosKtorClient(agent, json = json, followRedirects = true),
        create = ::PublicApi,
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun probe(
        publicApi: ApiProvider<PublicApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ServerProbe = BookOrbitProbe(publicApi, ErrorMapper(json))

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun signIn(
        store: SessionStore,
        pendingOidc: PendingOidcStore,
        publicApi: ApiProvider<PublicApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        deviceLabel: DeviceLabelProvider,
    ): SourceSignIn = BookOrbitSignIn(store, pendingOidc, publicApi, ErrorMapper(json), deviceLabel)

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun tokenRenewer(
        store: ProfileStore,
        agent: UserAgent,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): SourceTokenRenewer {
        val refreshClient = newIosKtorClient(
            agent = agent,
            json = json,
            requestTimeoutMs = SilentRefreshCallTimeoutMs,
        )
        return BookOrbitTokenRenewer(store, ApiProvider(refreshClient, create = ::PublicApi))
    }
}
