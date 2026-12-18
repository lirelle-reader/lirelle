package app.tfdn.lirelle.source.komga.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.network.di.AuthenticatedKtorClient
import app.tfdn.lirelle.core.network.di.LongTransferOf
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.komga.comics.KomgaPageSource
import app.tfdn.lirelle.source.komga.comics.KomgaPagesApi
import app.tfdn.lirelle.source.komga.network.KomgaErrors
import app.tfdn.lirelle.source.komga.reading.KomgaFileApi
import app.tfdn.lirelle.source.komga.reading.KomgaReadingApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * What the open profile asks its Komga server to read its comics: their pages, and their places (the reader itself
 * is [KomgaLibraryModule]'s, beside the other repositories), with the profile's key.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object KomgaReadingModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun pagesApi(@AuthenticatedKtorClient client: HttpClient): KomgaPagesApi = KomgaPagesApi(client)

    /**
     * The server is the profile's own, never that of "whoever is signed in": a fetch that ends after its profile
     * closed has asked no other server for a page. One for the profile: the reading writes places with the formats
     * of the pages it keeps.
     */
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

    /** Whole book files (EPUBs and PDFs), on the profile's client with Komga's patience for long transfers. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun fileApi(
        @AuthenticatedClient client: OkHttpClient,
        @LongTransferOf(ServerKind.Komga) patience: Interceptor,
        @SourceOf(ServerKind.Komga) json: Json,
    ): KomgaFileApi = KomgaFileApi(newKtorClient(client.newBuilder().addInterceptor(patience).build(), json))
}
