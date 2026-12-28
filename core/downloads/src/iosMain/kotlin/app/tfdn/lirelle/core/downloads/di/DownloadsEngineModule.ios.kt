package app.tfdn.lirelle.core.downloads.di

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.Downloads
import app.tfdn.lirelle.core.downloads.engine.DownloadRunner
import app.tfdn.lirelle.core.downloads.engine.FileFetcher
import app.tfdn.lirelle.core.downloads.engine.IosBackgroundDownloadSession
import app.tfdn.lirelle.core.downloads.engine.IosUrlSessionDownloader
import app.tfdn.lirelle.core.downloads.job.IosDownloadNotifications
import app.tfdn.lirelle.core.downloads.job.IosQueueNotices
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.offline.RegistryDownloadedFiles
import app.tfdn.lirelle.core.downloads.store.DownloadFiles
import app.tfdn.lirelle.core.downloads.store.DownloadRegistry
import app.tfdn.lirelle.core.downloads.store.DownloadSettingsStore
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.ProfileStarter
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** iOS download engine: background `NSURLSession` fetchers, queue notifications, and profile lifecycle hooks. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object DownloadsEngineModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun downloadNotifications(): IosDownloadNotifications = IosDownloadNotifications()

    @Provides
    @SingleIn(ProfileScope::class)
    @Suppress("LongParameterList")
    fun fileFetcher(
        files: DownloadFiles,
        locations: DownloadLocations,
        backgroundSession: IosBackgroundDownloadSession,
        session: ProfileSession,
        settings: DownloadSettingsStore,
        registry: DownloadRegistry,
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
    ): FileFetcher = IosUrlSessionDownloader(
        files = files,
        locations = locations,
        backgroundSession = backgroundSession,
        profileId = session.profileId,
        userAgent = agent,
        sessionAuthorizer = authorizer,
        allowExpensiveNetwork = allowExpensiveProvider(settings, registry, forUpdate = false),
    )

    @Provides
    @SingleIn(ProfileScope::class)
    @BesideKept
    @Suppress("LongParameterList")
    fun updateFileFetcher(
        files: DownloadFiles,
        locations: DownloadLocations,
        backgroundSession: IosBackgroundDownloadSession,
        session: ProfileSession,
        settings: DownloadSettingsStore,
        registry: DownloadRegistry,
        agent: UserAgent,
        authorizer: IosSessionAuthorizer,
    ): FileFetcher = IosUrlSessionDownloader(
        files = files.updates,
        locations = locations,
        backgroundSession = backgroundSession,
        profileId = session.profileId,
        userAgent = agent,
        sessionAuthorizer = authorizer,
        allowExpensiveNetwork = allowExpensiveProvider(settings, registry, forUpdate = true),
    )

    /**
     * Keeps the audio file index, background download runner, and queue notifications active while the
     * profile is open.
     */
    @Provides
    @IntoSet
    fun downloadsStarter(
        runner: DownloadRunner,
        downloaded: RegistryDownloadedFiles,
        notices: IosQueueNotices,
        downloads: Downloads,
        backgroundSession: IosBackgroundDownloadSession,
    ): ProfileStarter = ProfileStarter { scope ->
        downloaded.start(scope)
        scope.launch { runner.run() }
        scope.launch { notices.run() }
        scope.launch {
            downloads.queue.collect { state ->
                backgroundSession.onQueueActiveChanged(state.active != null)
            }
        }
    }

    /** Cancels in-flight background URLSession tasks belonging to this profile when it closes. */
    @Provides
    @IntoSet
    fun cancelBackgroundDownloadsAtClose(
        backgroundSession: IosBackgroundDownloadSession,
        session: ProfileSession,
    ): ProfileCloser = ProfileCloser {
        backgroundSession.cancelTasks(profileId = session.profileId)
    }

    /** Dismisses queue notifications posted by this profile when it closes. */
    @Provides
    @IntoSet
    fun dismissQueueNoticesAtClose(notices: IosQueueNotices): ProfileCloser = ProfileCloser {
        notices.close()
    }
}

private fun allowExpensiveProvider(
    settings: DownloadSettingsStore,
    registry: DownloadRegistry,
    forUpdate: Boolean,
): suspend (BookId, DownloadFormat) -> Boolean = { bookId, format ->
    if (settings.settings.first().allowMetered) {
        true
    } else {
        val record = registry.book(bookId)?.formats?.firstOrNull { it.format == format }
        if (forUpdate) record?.update?.anyNetwork == true else record?.anyNetwork == true
    }
}
