package app.tfdn.lirelle.core.downloads.di

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.engine.DownloadRunner
import app.tfdn.lirelle.core.downloads.engine.FileFetcher
import app.tfdn.lirelle.core.downloads.engine.IosUrlSessionDownloader
import app.tfdn.lirelle.core.downloads.offline.RegistryDownloadedFiles
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileStarter
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.launch

/** iOS download engine: `NSURLSession` fetchers (kept + beside-kept updates) and profile runner starter. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object DownloadsEngineModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun fileFetcher(
        files: DownloadFiles,
        locations: DownloadLocations,
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
    ): FileFetcher = IosUrlSessionDownloader(
        files = files,
        locations = locations,
        userAgent = agent,
        sessionAuthorizer = authorizer,
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @BesideKept
    fun updateFileFetcher(
        files: DownloadFiles,
        locations: DownloadLocations,
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
    ): FileFetcher = IosUrlSessionDownloader(
        files = files.updates,
        locations = locations,
        userAgent = agent,
        sessionAuthorizer = authorizer,
    )

    /** Keeps the audio file index and background download runner active for as long as the profile is open. */
    @Provides
    @IntoSet
    fun downloadsStarter(
        runner: DownloadRunner,
        downloaded: RegistryDownloadedFiles,
    ): ProfileStarter = ProfileStarter { scope ->
        downloaded.start(scope)
        scope.launch { runner.run() }
    }
}
