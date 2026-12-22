package app.tfdn.lirelle.source.audiobookshelf.di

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
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.network.AbsLogout
import app.tfdn.lirelle.source.audiobookshelf.network.AbsOidcApi
import app.tfdn.lirelle.source.audiobookshelf.network.AbsProbe
import app.tfdn.lirelle.source.audiobookshelf.network.AbsPublicApi
import app.tfdn.lirelle.source.audiobookshelf.network.AbsSignIn
import app.tfdn.lirelle.source.audiobookshelf.network.AbsTokenRenewer
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json

private const val ProbeCallTimeoutMs = 5_000L
private const val SilentRefreshCallTimeoutMs = 8_000L

/** iOS app-scoped Audiobookshelf bindings: JSON configuration, server probe, and sign-in. */
@BindingContainer
@ContributesTo(AppScope::class)
object AbsNetworkModule {

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun json(): Json = AbsJson

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun probe(agent: UserAgent): ServerProbe = AbsProbe(
        AbsPublicApi(
            newIosKtorClient(
                agent = agent,
                json = AbsJson,
                followRedirects = true,
                requestTimeoutMs = ProbeCallTimeoutMs,
            ),
        ),
        AbsErrors(),
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun signIn(
        store: SessionStore,
        pendingOidc: PendingOidcStore,
        agent: UserAgent,
    ): SourceSignIn = AbsSignIn(
        store = store,
        api = AbsPublicApi(newIosKtorClient(agent, json = AbsJson, followRedirects = false)),
        oidcApi = AbsOidcApi(newIosKtorClient(agent, json = AbsJson, followRedirects = false)),
        pendingOidc = pendingOidc,
        errors = AbsErrors(),
        logout = AbsLogout(agent),
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun tokenRenewer(
        store: ProfileStore,
        agent: UserAgent,
    ): SourceTokenRenewer {
        val refreshClient = newIosKtorClient(
            agent = agent,
            json = AbsJson,
            followRedirects = false,
            requestTimeoutMs = SilentRefreshCallTimeoutMs,
        )
        return AbsTokenRenewer(store, AbsPublicApi(refreshClient))
    }
}
