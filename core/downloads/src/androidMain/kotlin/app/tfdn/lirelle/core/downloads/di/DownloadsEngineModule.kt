package app.tfdn.lirelle.core.downloads.di

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.DownloadRefusals
import app.tfdn.lirelle.core.downloads.engine.Downloader
import app.tfdn.lirelle.core.downloads.engine.FileFetcher
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.network.di.LongTransfer
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * The authenticated client, patient with a book's files ([LongTransfer]): a download that stalls for a moment
 * goes on. On connections of its own.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadClient

/** What fetches a profile's files: with its client, into its folders. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object DownloadsEngineModule {

    @Provides
    @SingleIn(ProfileScope::class)
    @DownloadClient
    fun downloadClient(
        @AuthenticatedClient client: OkHttpClient,
        @LongTransfer patience: Interceptor,
    ): OkHttpClient =
        client.newBuilder()
            // On the pages' connection, a download would make every page and cover wait behind it.
            .connectionPool(ConnectionPool())
            .addInterceptor(patience)
            .build()

    /** Where each kept file is served, and what a refusal of the server is, come from the profile's source. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun downloader(
        @DownloadClient client: OkHttpClient,
        files: DownloadFiles,
        locations: DownloadLocations,
        refusals: DownloadRefusals,
    ): Downloader = Downloader(client, files, locations, refusals, Dispatchers.IO)

    /** The same downloader with another target: the files of an update never go over the kept ones. */
    @Provides
    @SingleIn(ProfileScope::class)
    @BesideKept
    fun updateDownloader(
        @DownloadClient client: OkHttpClient,
        files: DownloadFiles,
        locations: DownloadLocations,
        refusals: DownloadRefusals,
    ): Downloader = Downloader(client, files.updates, locations, refusals, Dispatchers.IO)
}

@ContributesTo(ProfileScope::class)
interface DownloadsEngineBindings {

    @Binds
    fun fileFetcher(downloader: Downloader): FileFetcher

    @Binds
    @BesideKept
    fun updateFileFetcher(@BesideKept downloader: Downloader): FileFetcher
}
