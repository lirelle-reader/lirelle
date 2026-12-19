package app.tfdn.lirelle.source.komga.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.di.AuthenticatedKtorClient
import app.tfdn.lirelle.core.network.di.LongTransferKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.komga.comics.KomgaPageSource
import app.tfdn.lirelle.source.komga.comics.KomgaPagesApi
import app.tfdn.lirelle.source.komga.downloads.KomgaDownloadLocations
import app.tfdn.lirelle.source.komga.library.KomgaLibraryApi
import app.tfdn.lirelle.source.komga.network.KomgaAccountApi
import app.tfdn.lirelle.source.komga.network.KomgaAccountRepository
import app.tfdn.lirelle.source.komga.network.KomgaErrors
import app.tfdn.lirelle.source.komga.network.KomgaKeyAuthorizer
import app.tfdn.lirelle.source.komga.reading.KomgaFileApi
import app.tfdn.lirelle.source.komga.reading.KomgaReadingApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient

/** iOS profile-scoped Komga authorizer, APIs, comic page source, account repository, and download locations. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object KomgaNetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Komga)
    fun authorizer(session: ProfileSession): IosSessionAuthorizer = KomgaKeyAuthorizer(session)

    @Provides
    @SingleIn(ProfileScope::class)
    fun accountApi(@AuthenticatedKtorClient client: HttpClient): KomgaAccountApi = KomgaAccountApi(client)

    @Provides
    @SingleIn(ProfileScope::class)
    fun libraryApi(@AuthenticatedKtorClient client: HttpClient): KomgaLibraryApi = KomgaLibraryApi(client)

    @Provides
    @SingleIn(ProfileScope::class)
    fun pagesApi(@AuthenticatedKtorClient client: HttpClient): KomgaPagesApi = KomgaPagesApi(client)

    @Provides
    @SingleIn(ProfileScope::class)
    fun komgaPages(session: ProfileSession, api: KomgaPagesApi): KomgaPageSource =
        KomgaPageSource(api, KomgaErrors()) { session.session.value.serverUrl }

    @Provides
    @SourceOf(ServerKind.Komga)
    fun pages(pages: KomgaPageSource): PageSource = pages

    @Provides
    @SingleIn(ProfileScope::class)
    fun readingApi(@AuthenticatedKtorClient client: HttpClient): KomgaReadingApi = KomgaReadingApi(client)

    @Provides
    @SingleIn(ProfileScope::class)
    fun fileApi(@LongTransferKtorClient client: HttpClient): KomgaFileApi = KomgaFileApi(client)

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Komga)
    fun accountRepository(session: ProfileSession, api: KomgaAccountApi): AccountRepository =
        KomgaAccountRepository(session, api, KomgaErrors())

    @Provides
    @SourceOf(ServerKind.Komga)
    fun downloadLocations(
        session: ProfileSession,
        @SourceOf(ServerKind.Komga) pages: PageSource,
    ): DownloadLocations = KomgaDownloadLocations(pages) { session.session.value.serverUrl }
}
