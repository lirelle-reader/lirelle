package app.tfdn.lirelle.source.kavita.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosAuthenticatedKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.kavita.comics.KavitaPageSource
import app.tfdn.lirelle.source.kavita.downloads.KavitaDownloadLocations
import app.tfdn.lirelle.source.kavita.library.IosKavitaTitles
import app.tfdn.lirelle.source.kavita.library.KavitaLibraryApi
import app.tfdn.lirelle.source.kavita.library.KavitaTitles
import app.tfdn.lirelle.source.kavita.network.KavitaAccountApi
import app.tfdn.lirelle.source.kavita.network.KavitaAccountRepository
import app.tfdn.lirelle.source.kavita.network.KavitaErrors
import app.tfdn.lirelle.source.kavita.network.KavitaKeyAuthorizer
import app.tfdn.lirelle.source.kavita.reading.KavitaReadingApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json

/** Profile-scoped Kavita Darwin Ktor clients configured with Kavita's [Json]. */
class KavitaHttpClients(
    val standard: HttpClient,
    val longTransfer: HttpClient,
)

/** iOS profile-scoped Kavita authorizer, APIs, comic pages, account repository, download locations, and titles. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object KavitaNetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Kavita)
    fun authorizer(session: ProfileSession): IosSessionAuthorizer = KavitaKeyAuthorizer(session)

    @Provides
    @SingleIn(ProfileScope::class)
    fun httpClients(
        agent: UserAgent,
        @SourceOf(ServerKind.Kavita) authorizer: IosSessionAuthorizer,
        @SourceOf(ServerKind.Kavita) json: Json,
    ): KavitaHttpClients = KavitaHttpClients(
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
    fun accountApi(clients: KavitaHttpClients): KavitaAccountApi = KavitaAccountApi(clients.standard)

    @Provides
    @SingleIn(ProfileScope::class)
    fun libraryApi(clients: KavitaHttpClients): KavitaLibraryApi = KavitaLibraryApi(clients.standard)

    @Provides
    @SingleIn(ProfileScope::class)
    fun readingApi(clients: KavitaHttpClients): KavitaReadingApi = KavitaReadingApi(clients.longTransfer)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Kavita)
    fun accountRepository(session: ProfileSession, api: KavitaAccountApi): AccountRepository =
        KavitaAccountRepository(session, api, KavitaErrors())

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Kavita)
    fun pages(api: KavitaReadingApi, session: ProfileSession): PageSource =
        KavitaPageSource(api, KavitaErrors()) { session.session.value.serverUrl }

    @Provides
    @SourceOf(ServerKind.Kavita)
    fun downloadLocations(@SourceOf(ServerKind.Kavita) pages: PageSource, session: ProfileSession): DownloadLocations =
        KavitaDownloadLocations(pages) { session.session.value.serverUrl }

    @Provides
    fun titles(): KavitaTitles = IosKavitaTitles()
}
