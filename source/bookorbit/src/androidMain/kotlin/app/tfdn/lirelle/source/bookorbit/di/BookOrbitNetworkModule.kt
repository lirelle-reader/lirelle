package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.network.DeviceLabelProvider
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
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** How long one attempt of a silent token renewal may take. */
private const val SilentRefreshCallTimeoutSeconds = 8L

/**
 * What reaches a BookOrbit server before anyone is signed in: telling its servers from others, and signing in
 * to them — there is no profile yet. The app sends there what is BookOrbit's.
 */
@BindingContainer
@ContributesTo(AppScope::class)
object BookOrbitNetworkModule {

    /** How BookOrbit's answers are read, for every API of the source; another kind reads its own its way. */
    @Provides
    @SingleIn(AppScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun json(): Json = ApiJson

    @Provides
    @SingleIn(AppScope::class)
    fun publicApi(
        @PublicClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ApiProvider<PublicApi> = ApiProvider(
        client = client,
        json = json,
        delegateRedirectsToOkHttp = false,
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
        @PublicClient client: OkHttpClient,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): SourceTokenRenewer {
        val refreshClient = client.newBuilder()
            .retryOnConnectionFailure(false)
            .callTimeout(SilentRefreshCallTimeoutSeconds, TimeUnit.SECONDS)
            .build()
        return BookOrbitTokenRenewer(store, ApiProvider(refreshClient, json, create = ::PublicApi))
    }
}
