package app.tfdn.lirelle.source.audiobookshelf.di

import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.network.SourceTokenRenewer
import app.tfdn.lirelle.core.network.di.PublicClient
import app.tfdn.lirelle.core.session.PendingOidcStore
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import app.tfdn.lirelle.source.audiobookshelf.network.AbsLogout
import app.tfdn.lirelle.source.audiobookshelf.network.AbsSignIn
import app.tfdn.lirelle.source.audiobookshelf.network.AbsTokenRenewer
import app.tfdn.lirelle.source.audiobookshelf.network.absOidcApi
import app.tfdn.lirelle.source.audiobookshelf.network.absProbe
import app.tfdn.lirelle.source.audiobookshelf.network.absPublicApi
import app.tfdn.lirelle.source.audiobookshelf.network.absRefreshApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okhttp3.OkHttpClient

/**
 * What reaches an Audiobookshelf server before anyone is signed in: telling its servers from others, and signing in
 * to them — there is no profile yet. The app sends there what is Audiobookshelf's. Every client is made from the
 * public one, which names the app on each request.
 */
@BindingContainer
@ContributesTo(AppScope::class)
object AbsNetworkModule {

    /** Its status, asked of an address: given up after five seconds. */
    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun probe(@PublicClient client: OkHttpClient): ServerProbe = absProbe(client)

    /**
     * Signing in, by a name and a password or through the server's provider in the browser, and closing the sessions
     * the app lets go of, soon given up when the server does not answer.
     */
    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun signIn(
        store: SessionStore,
        pendingOidc: PendingOidcStore,
        @PublicClient client: OkHttpClient,
    ): SourceSignIn = AbsSignIn(
        store = store,
        api = absPublicApi(client),
        oidcApi = absOidcApi(client),
        pendingOidc = pendingOidc,
        errors = AbsErrors(),
        logout = AbsLogout(client),
    )

    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun tokenRenewer(
        store: ProfileStore,
        @PublicClient client: OkHttpClient,
    ): SourceTokenRenewer = AbsTokenRenewer(store, absRefreshApi(client))
}
