package app.tfdn.lirelle.source.kavita.di

import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.kavita.network.KavitaErrors
import app.tfdn.lirelle.source.kavita.network.KavitaJson
import app.tfdn.lirelle.source.kavita.network.KavitaProbe
import app.tfdn.lirelle.source.kavita.network.KavitaPublicApi
import app.tfdn.lirelle.source.kavita.network.KavitaRevocation
import app.tfdn.lirelle.source.kavita.network.KavitaSignIn
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

private const val ProbeCallTimeoutMs = 5_000L

/** iOS app-scoped Kavita bindings: JSON configuration, public API, server probe, and sign-in. */
@BindingContainer
@ContributesTo(AppScope::class)
object KavitaNetworkModule {

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Kavita)
    fun json(): Json = KavitaJson

    @Provides
    @SingleIn(AppScope::class)
    fun publicApi(
        agent: UserAgent,
        @SourceOf(ServerKind.Kavita) json: Json,
    ): KavitaPublicApi = KavitaPublicApi(
        newIosKtorClient(agent, json = json, followRedirects = false),
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Kavita)
    fun probe(
        agent: UserAgent,
        @SourceOf(ServerKind.Kavita) json: Json,
    ): ServerProbe = KavitaProbe(
        KavitaPublicApi(
            newIosKtorClient(
                agent = agent,
                json = json,
                followRedirects = true,
                requestTimeoutMs = ProbeCallTimeoutMs,
            ),
        ),
        KavitaErrors(),
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Kavita)
    fun signIn(
        store: SessionStore,
        publicApi: KavitaPublicApi,
        deviceLabel: DeviceLabelProvider,
        agent: UserAgent,
        @SourceOf(ServerKind.Kavita) json: Json,
    ): SourceSignIn = KavitaSignIn(store, publicApi, KavitaErrors(), deviceLabel, KavitaRevocation(agent, json))
}
