package app.tfdn.lirelle.source.kavita.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.DownloadRefusals
import app.tfdn.lirelle.core.network.AccountPictures
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.SessionAuthorizer
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.network.di.LongTransferOf
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.kavita.comics.KavitaPageSource
import app.tfdn.lirelle.source.kavita.downloads.KavitaDownloadLocations
import app.tfdn.lirelle.source.kavita.downloads.KavitaDownloadRefusals
import app.tfdn.lirelle.source.kavita.library.KavitaLibraryApi
import app.tfdn.lirelle.source.kavita.network.KavitaAccountApi
import app.tfdn.lirelle.source.kavita.network.KavitaAccountPictures
import app.tfdn.lirelle.source.kavita.network.KavitaAccountRepository
import app.tfdn.lirelle.source.kavita.network.KavitaErrors
import app.tfdn.lirelle.source.kavita.network.KavitaFilePatience
import app.tfdn.lirelle.source.kavita.network.KavitaKeyAuthorizer
import app.tfdn.lirelle.source.kavita.reading.KavitaReadingApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * What speaks to the open profile's Kavita server as its account: its key, which the authenticated client of
 * `core/network` asks for, what is asked about the account itself and of its library, where its picture is
 * (nowhere), its pages, its kept files (none until #52), and which of its requests are long transfers (its whole
 * files).
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object KavitaNetworkProfileModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Kavita)
    fun authorizer(session: ProfileSession): SessionAuthorizer = KavitaKeyAuthorizer(session)

    @Provides
    @SingleIn(ProfileScope::class)
    fun accountApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.Kavita) json: Json,
    ): KavitaAccountApi = KavitaAccountApi(newKtorClient(client, json))

    /** The library is read with the profile's client: a key the server refuses marks the profile there. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun libraryApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.Kavita) json: Json,
    ): KavitaLibraryApi = KavitaLibraryApi(newKtorClient(client, json))

    /**
     * What reading asks (progress, pages, files, history) goes through the profile's client too, its whole files
     * waited for as long transfers.
     */
    @Provides
    @SingleIn(ProfileScope::class)
    fun readingApi(
        @AuthenticatedClient client: OkHttpClient,
        @SourceOf(ServerKind.Kavita) json: Json,
        @LongTransferOf(ServerKind.Kavita) patience: Interceptor,
    ): KavitaReadingApi = KavitaReadingApi(
        newKtorClient(
            client.newBuilder().addInterceptor(patience).build(),
            json,
            delegateRedirectsToOkHttp = true,
        ),
    )

    /** The account is read with the profile's client: a key the server refuses marks the profile there. */
    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Kavita)
    fun accountRepository(session: ProfileSession, api: KavitaAccountApi): AccountRepository =
        KavitaAccountRepository(session, api, KavitaErrors())

    @Provides
    @SourceOf(ServerKind.Kavita)
    fun accountPictures(): AccountPictures = KavitaAccountPictures

    /** Kavita's file routes, told by their paths: one instance for every client that installs it. */
    @Provides
    @SingleIn(ProfileScope::class)
    @LongTransferOf(ServerKind.Kavita)
    fun longTransfer(): Interceptor = KavitaFilePatience()

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Kavita)
    fun pages(api: KavitaReadingApi, session: ProfileSession): PageSource =
        KavitaPageSource(api, KavitaErrors()) { session.session.value.serverUrl }

    /** Made for each object that takes it, as the other sources': it holds nothing but the profile's pages. */
    @Provides
    @SourceOf(ServerKind.Kavita)
    fun downloadLocations(@SourceOf(ServerKind.Kavita) pages: PageSource, session: ProfileSession): DownloadLocations =
        KavitaDownloadLocations(pages) { session.session.value.serverUrl }

    @Provides
    @SourceOf(ServerKind.Kavita)
    fun downloadRefusals(): DownloadRefusals = KavitaDownloadRefusals()
}
