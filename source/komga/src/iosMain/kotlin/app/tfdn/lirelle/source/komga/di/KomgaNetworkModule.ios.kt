package app.tfdn.lirelle.source.komga.di

import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.komga.network.KomgaErrors
import app.tfdn.lirelle.source.komga.network.KomgaJson
import app.tfdn.lirelle.source.komga.network.KomgaProbe
import app.tfdn.lirelle.source.komga.network.KomgaPublicApi
import app.tfdn.lirelle.source.komga.network.KomgaRevocation
import app.tfdn.lirelle.source.komga.network.KomgaSignIn
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

private const val ProbeCallTimeoutMs = 5_000L

/** iOS app-scoped Komga bindings: JSON configuration, public API, server probe, and sign-in. */
@BindingContainer
@ContributesTo(AppScope::class)
object KomgaNetworkModule {

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Komga)
    fun json(): Json = KomgaJson

    @Provides
    @SingleIn(AppScope::class)
    fun publicApi(
        agent: UserAgent,
        @SourceOf(ServerKind.Komga) json: Json,
    ): KomgaPublicApi = KomgaPublicApi(
        newIosKtorClient(agent, json = json, followRedirects = false),
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Komga)
    fun probe(
        agent: UserAgent,
        @SourceOf(ServerKind.Komga) json: Json,
    ): ServerProbe = KomgaProbe(
        KomgaPublicApi(
            newIosKtorClient(
                agent = agent,
                json = json,
                followRedirects = true,
                requestTimeoutMs = ProbeCallTimeoutMs,
            ),
        ),
        KomgaErrors(),
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Komga)
    fun signIn(
        store: SessionStore,
        publicApi: KomgaPublicApi,
        deviceLabel: DeviceLabelProvider,
        agent: UserAgent,
        @SourceOf(ServerKind.Komga) json: Json,
    ): SourceSignIn = KomgaSignIn(store, publicApi, KomgaErrors(), deviceLabel, KomgaRevocation(agent, json))
}
