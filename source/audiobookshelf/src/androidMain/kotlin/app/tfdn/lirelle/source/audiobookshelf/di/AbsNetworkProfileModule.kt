package app.tfdn.lirelle.source.audiobookshelf.di

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.DownloadRefusals
import app.tfdn.lirelle.core.network.AccountPictures
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.SessionAuthorizer
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.network.di.LongTransferOf
import app.tfdn.lirelle.core.network.di.PublicClient
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.ProfileRefreshLocks
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.source.audiobookshelf.comics.NoAbsPages
import app.tfdn.lirelle.source.audiobookshelf.downloads.AbsDownloadLocations
import app.tfdn.lirelle.source.audiobookshelf.downloads.AbsDownloadRefusals
import app.tfdn.lirelle.source.audiobookshelf.library.AbsLibraryClient
import app.tfdn.lirelle.source.audiobookshelf.network.AbsAccountApi
import app.tfdn.lirelle.source.audiobookshelf.network.AbsAccountPictures
import app.tfdn.lirelle.source.audiobookshelf.network.AbsAccountRepository
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import app.tfdn.lirelle.source.audiobookshelf.network.AbsFilePatience
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.network.AbsTokenRefresher
import app.tfdn.lirelle.source.audiobookshelf.network.absRefreshApi
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookFileApi
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlin.time.Clock
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * What speaks to the open profile's Audiobookshelf server as its account: its tokens and their renewal, which the
 * authenticated client of `core/network` asks for, what is asked about the account itself, where its picture is
 * (nowhere), its pages (none) and kept files (none until #70), and which of its requests are long transfers: its
 * audio files and its ebooks.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object AbsNetworkProfileModule {

    /** The renewal has its own client, made from the public one ([absRefreshApi]): its retry is the authorizer's. */
    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun authorizer(
        session: ProfileSession,
        locks: ProfileRefreshLocks,
        @PublicClient client: OkHttpClient,
    ): SessionAuthorizer = AbsTokenRefresher(
        session = session,
        api = absRefreshApi(client),
        now = Clock.System::now,
        mutex = locks.lockFor(session.profileId),
    )

    @Provides
    @SingleIn(ProfileScope::class)
    fun accountApi(@AuthenticatedClient client: OkHttpClient): AbsAccountApi =
        AbsAccountApi(newKtorClient(client, AbsJson, delegateRedirectsToOkHttp = true))

    /** The library's routes, on the profile's client: its token goes with each call, and is renewed. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun libraryApi(@AuthenticatedClient client: OkHttpClient): AbsLibraryClient =
        AbsLibraryClient(newKtorClient(client, AbsJson, delegateRedirectsToOkHttp = true))

    /**
     * The ebooks' files, on the profile's client with Audiobookshelf's patience for long transfers: a whole ebook can
     * take longer to come than an ordinary answer is waited for.
     */
    @Provides
    @SingleIn(ProfileScope::class)
    fun ebookFileApi(
        @AuthenticatedClient client: OkHttpClient,
        @LongTransferOf(ServerKind.Audiobookshelf) patience: Interceptor,
    ): AbsEbookFileApi = AbsEbookFileApi(
        newKtorClient(client.newBuilder().addInterceptor(patience).build(), AbsJson, delegateRedirectsToOkHttp = true),
    )

    /** The account is read with the profile's client: a session the server refuses to renew marks the profile there. */
    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun accountRepository(session: ProfileSession, api: AbsAccountApi): AccountRepository =
        AbsAccountRepository(session, api, AbsErrors())

    @Provides
    @SourceOf(ServerKind.Audiobookshelf)
    fun accountPictures(): AccountPictures = AbsAccountPictures

    /** Audiobookshelf's audio files and ebooks, told by their paths: one instance for every client that installs it. */
    @Provides
    @SingleIn(ProfileScope::class)
    @LongTransferOf(ServerKind.Audiobookshelf)
    fun longTransfer(): Interceptor = AbsFilePatience()

    @Provides
    @SingleIn(ProfileScope::class)
    @SourceOf(ServerKind.Audiobookshelf)
    fun pages(): PageSource = NoAbsPages()

    /** Made for each object that takes it, as the other sources': it holds nothing. */
    @Provides
    @SourceOf(ServerKind.Audiobookshelf)
    fun downloadLocations(session: ProfileSession): DownloadLocations =
        AbsDownloadLocations { session.session.value.serverUrl }

    @Provides
    @SourceOf(ServerKind.Audiobookshelf)
    fun downloadRefusals(): DownloadRefusals = AbsDownloadRefusals()
}
