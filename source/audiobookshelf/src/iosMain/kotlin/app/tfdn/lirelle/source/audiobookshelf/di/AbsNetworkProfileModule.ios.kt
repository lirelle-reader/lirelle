package app.tfdn.lirelle.source.audiobookshelf.di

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
import app.tfdn.lirelle.source.audiobookshelf.comics.NoAbsPages
import app.tfdn.lirelle.source.audiobookshelf.downloads.AbsDownloadLocations
import app.tfdn.lirelle.source.audiobookshelf.library.AbsLibraryClient
import app.tfdn.lirelle.source.audiobookshelf.network.AbsAccountApi
import app.tfdn.lirelle.source.audiobookshelf.network.AbsAccountRepository
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.network.AbsPublicApi
import app.tfdn.lirelle.source.audiobookshelf.network.AbsTokenRefresher
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookFileApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlin.time.Clock

private const val RefreshCallTimeoutMs = 8_000L

/** Profile-scoped Audiobookshelf Darwin Ktor clients configured with [AbsJson]. */
class AbsHttpClients(
    val standard: HttpClient,
    val longTransfer: HttpClient,
)

/** iOS profile-scoped Audiobookshelf authorizer, APIs, account repository, pages, and download locations. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AbsNetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun authorizer(
        session: ProfileSession,
        locks: ProfileRefreshLocks,
        agent: UserAgent,
    ): IosSessionAuthorizer {
        val refreshClient = newIosKtorClient(
            agent = agent,
            json = AbsJson,
            followRedirects = false,
            requestTimeoutMs = RefreshCallTimeoutMs,
        )
        return AbsTokenRefresher(
            session = session,
            api = AbsPublicApi(refreshClient),
            now = Clock.System::now,
            mutex = locks.lockFor(session.profileId),
        )
    }

    @Provides
    @SingleIn(ProfileScope::class)
    fun httpClients(
        agent: UserAgent,
        @SourceOf(ServerKind.Audiobookshelf) authorizer: IosSessionAuthorizer,
    ): AbsHttpClients = AbsHttpClients(
        standard = newIosAuthenticatedKtorClient(agent, authorizer, json = AbsJson),
        longTransfer = newIosAuthenticatedKtorClient(
            agent = agent,
            authorizer = authorizer,
            json = AbsJson,
            requestTimeoutMs = authorizer.longTransferTimeoutMs,
        ),
    )

    @Provides
    @SingleIn(ProfileScope::class)
    fun accountApi(clients: AbsHttpClients): AbsAccountApi = AbsAccountApi(clients.standard)

    @Provides
    @SingleIn(ProfileScope::class)
    fun libraryApi(clients: AbsHttpClients): AbsLibraryClient = AbsLibraryClient(clients.standard)

    @Provides
    @SingleIn(ProfileScope::class)
    fun ebookFileApi(clients: AbsHttpClients): AbsEbookFileApi = AbsEbookFileApi(clients.longTransfer)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun accountRepository(session: ProfileSession, api: AbsAccountApi): AccountRepository =
        AbsAccountRepository(session, api, AbsErrors())

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun pages(): PageSource = NoAbsPages()

    @Provides
    @SourceOf(ServerKind.Audiobookshelf)
    fun downloadLocations(session: ProfileSession): DownloadLocations =
        AbsDownloadLocations { session.session.value.serverUrl }
}
