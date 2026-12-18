package app.tfdn.lirelle.source.komga.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.DownloadRefusals
import app.tfdn.lirelle.core.network.AccountPictures
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.SessionAuthorizer
import app.tfdn.lirelle.core.network.di.AuthenticatedKtorClient
import app.tfdn.lirelle.core.network.di.LongTransferOf
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.komga.downloads.KomgaDownloadLocations
import app.tfdn.lirelle.source.komga.downloads.KomgaDownloadRefusals
import app.tfdn.lirelle.source.komga.library.KomgaLibraryApi
import app.tfdn.lirelle.source.komga.network.KomgaAccountApi
import app.tfdn.lirelle.source.komga.network.KomgaAccountPictures
import app.tfdn.lirelle.source.komga.network.KomgaAccountRepository
import app.tfdn.lirelle.source.komga.network.KomgaErrors
import app.tfdn.lirelle.source.komga.network.KomgaFilePatience
import app.tfdn.lirelle.source.komga.network.KomgaKeyAuthorizer
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import okhttp3.Interceptor

/**
 * What speaks to the open profile's Komga server as its account: its key, which the authenticated client of
 * `core/network` asks for, what is asked about the account itself and about its library, where its picture is
 * (nowhere), where its kept files are fetched (pages only until 3c), and which of its requests are long transfers
 * (none yet). Its comics' pages and reading are [KomgaReadingModule]'s.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object KomgaNetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Komga)
    fun authorizer(session: ProfileSession): SessionAuthorizer = KomgaKeyAuthorizer(session)

    @Provides
    @SingleIn(ProfileScope::class)
    fun accountApi(@AuthenticatedKtorClient client: HttpClient): KomgaAccountApi = KomgaAccountApi(client)

    @Provides
    @SingleIn(ProfileScope::class)
    fun libraryApi(@AuthenticatedKtorClient client: HttpClient): KomgaLibraryApi = KomgaLibraryApi(client)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Komga)
    fun accountRepository(session: ProfileSession, api: KomgaAccountApi): AccountRepository =
        KomgaAccountRepository(session, api, KomgaErrors())

    @Provides
    @SourceOf(ServerKind.Komga)
    fun accountPictures(): AccountPictures = KomgaAccountPictures

    @Provides
    @SingleIn(ProfileScope::class)
    @LongTransferOf(ServerKind.Komga)
    fun longTransfer(): Interceptor = KomgaFilePatience()

    /** Made for each object that takes it, as BookOrbit's: it holds the profile's pages and server URL. */
    @Provides
    @SourceOf(ServerKind.Komga)
    fun downloadLocations(
        session: ProfileSession,
        @SourceOf(ServerKind.Komga) pages: PageSource,
    ): DownloadLocations = KomgaDownloadLocations(pages) { session.session.value.serverUrl }

    @Provides
    @SourceOf(ServerKind.Komga)
    fun downloadRefusals(): DownloadRefusals = KomgaDownloadRefusals()
}
