package app.tfdn.lirelle.source.bookorbit.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosAuthenticatedKtorClient
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileRefreshLocks
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.bookorbit.comics.BookOrbitPageSource
import app.tfdn.lirelle.source.bookorbit.comics.ComicsApi
import app.tfdn.lirelle.core.watch.WatchDownloadSource
import app.tfdn.lirelle.source.bookorbit.downloads.BookOrbitDownloadLocations
import app.tfdn.lirelle.source.bookorbit.downloads.BookOrbitWatchDownloadSource
import app.tfdn.lirelle.source.bookorbit.downloads.WatchDownloadApi
import app.tfdn.lirelle.source.bookorbit.network.AccountApi
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitTokenRefresher
import app.tfdn.lirelle.source.bookorbit.network.DefaultAccountRepository
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.PublicApi
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlin.time.Clock
import kotlinx.serialization.json.Json

private const val RefreshCallTimeoutMs = 8_000L

/** Profile-scoped BookOrbit Darwin Ktor clients configured with BookOrbit's [Json]. */
class BookOrbitHttpClients(
    val standard: HttpClient,
    val longTransfer: HttpClient,
)

/** iOS profile-scoped BookOrbit networking, account, server features, comic pages, and download locations. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object BookOrbitNetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun authorizer(
        session: ProfileSession,
        locks: ProfileRefreshLocks,
        agent: UserAgent,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): IosSessionAuthorizer {
        val refreshClient = newIosKtorClient(
            agent = agent,
            json = json,
            requestTimeoutMs = RefreshCallTimeoutMs,
        )
        return BookOrbitTokenRefresher(
            session = session,
            publicApi = ApiProvider(refreshClient, create = ::PublicApi),
            now = Clock.System::now,
            mutex = locks.lockFor(session.profileId),
        )
    }

    @Provides
    @SingleIn(ProfileScope::class)
    fun httpClients(
        agent: UserAgent,
        @SourceOf(ServerKind.BookOrbit) authorizer: IosSessionAuthorizer,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): BookOrbitHttpClients = BookOrbitHttpClients(
        standard = newIosAuthenticatedKtorClient(agent, authorizer, json = json),
        longTransfer = newIosAuthenticatedKtorClient(
            agent = agent,
            authorizer = authorizer,
            json = json,
            requestTimeoutMs = authorizer.longTransferTimeoutMs,
        ),
    )

    @Provides
    @SingleIn(ProfileScope::class)
    fun accountApi(clients: BookOrbitHttpClients): ApiProvider<AccountApi> =
        ApiProvider(clients.standard, create = ::AccountApi)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun accountRepository(
        session: ProfileSession,
        api: ApiProvider<AccountApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): AccountRepository = DefaultAccountRepository(session, api, ErrorMapper(json))

    @Provides
    @SingleIn(ProfileScope::class)
    fun serverFeatures(
        session: ProfileSession,
        api: ApiProvider<AccountApi>,
        @SourceOf(ServerKind.BookOrbit) json: Json,
    ): ServerFeatures = ServerFeatures(api, ErrorMapper(json)) { session.session.value.serverUrl }

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun pageSource(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        session: ProfileSession,
    ): PageSource = BookOrbitPageSource(
        api = ApiProvider(clients.standard, create = ::ComicsApi),
        errors = ErrorMapper(json),
    ) { session.session.value.serverUrl }

    @Provides
    @SourceOf(ServerKind.BookOrbit)
    fun locations(bookOrbit: BookOrbitDownloadLocations): DownloadLocations = bookOrbit

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.BookOrbit)
    fun watchDownloadSource(
        clients: BookOrbitHttpClients,
        @SourceOf(ServerKind.BookOrbit) json: Json,
        features: ServerFeatures,
        session: ProfileSession,
    ): WatchDownloadSource = BookOrbitWatchDownloadSource(
        api = ApiProvider(clients.standard, create = ::WatchDownloadApi),
        errors = ErrorMapper(json),
        features = features,
        serverUrl = { session.session.value.serverUrl },
    )
}
