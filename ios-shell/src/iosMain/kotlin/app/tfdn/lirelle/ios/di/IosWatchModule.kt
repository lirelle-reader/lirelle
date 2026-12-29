package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.audio.position.ListeningConflicts
import app.tfdn.lirelle.core.audio.position.ListeningSessionSender
import app.tfdn.lirelle.core.audio.position.PlaybackFlusher
import app.tfdn.lirelle.core.audio.position.PlaybackOutbox
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.settings.PlayerSettingsStore
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import app.tfdn.lirelle.core.network.di.LongTransferKtorClient
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.SourceOf
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.core.watch.IosWatchBridge
import app.tfdn.lirelle.core.watch.IosWatchConnectivityRegistry
import app.tfdn.lirelle.core.watch.IosWatchFileStager
import app.tfdn.lirelle.core.watch.UnsupportedWatchDownloadSource
import app.tfdn.lirelle.core.watch.WatchBridge
import app.tfdn.lirelle.core.watch.WatchDownloadSource
import app.tfdn.lirelle.ios.watch.IosWatchBookPreparer
import app.tfdn.lirelle.ios.watch.IosWatchPlaybackSink
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Exposes the open profile's [WatchBridge] to [ViewModelScope]. */
@ContributesTo(ProfileScope::class)
interface IosWatchProfileEntry {
    fun watchBridge(): WatchBridge
}

/** Provides the open profile's [WatchBridge] to ViewModels on iOS. */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object IosWatchViewModelBridge {
    @Provides
    fun watchBridge(current: CurrentProfile): WatchBridge =
        current.entry<IosWatchProfileEntry>().watchBridge()
}

/** Owns the profile-scoped [IosWatchBridge] and detaches it from [IosWatchConnectivityRegistry] on close. */
internal class IosWatchBridgeHandle(
    private val scope: CoroutineScope,
    val bridge: IosWatchBridge,
) {
    fun close() {
        IosWatchConnectivityRegistry.detachReceiver(bridge)
        scope.cancel()
        bridge.close()
    }
}

/** Wires the Apple Watch `WatchConnectivity` [WatchBridge] into each open iOS profile's Metro DI graph. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object IosWatchModule {

    @Provides
    fun watchDownloadSource(
        session: ProfileSession,
        @SourceOf(ServerKind.BookOrbit) bookOrbit: () -> WatchDownloadSource,
    ): WatchDownloadSource = when (session.kind) {
        ServerKind.BookOrbit -> bookOrbit()
        else -> UnsupportedWatchDownloadSource
    }

    @Provides
    @SingleIn(ProfileScope::class)
    @Suppress("LongParameterList") // Wires profile-scoped watch bridge collaborators.
    internal fun watchBridgeHandle(
        session: ProfileSession,
        @ProfileLife profileScope: CoroutineScope,
        library: LibraryRepository,
        audio: AudioRepository,
        readAlong: ReadAlongRepository,
        downloadedFiles: DownloadedFiles,
        playbackStore: PlaybackStore,
        playerSettings: PlayerSettingsStore,
        watchDownloadSource: WatchDownloadSource,
        @LongTransferKtorClient httpClient: HttpClient,
        playbackOutbox: PlaybackOutbox,
        playbackFlusher: PlaybackFlusher,
        listeningConflicts: ListeningConflicts,
        sessionSender: ListeningSessionSender,
    ): IosWatchBridgeHandle {
        val parentJob = profileScope.coroutineContext[Job]
        val exceptionHandler = profileScope.coroutineContext[CoroutineExceptionHandler]
        val scope = CoroutineScope(
            SupervisorJob(parentJob) + Dispatchers.Default + (exceptionHandler ?: EmptyCoroutineContext),
        )
        val preparer = IosWatchBookPreparer(
            session = session,
            library = library,
            audio = audio,
            readAlong = readAlong,
            downloadedFiles = downloadedFiles,
            playbackStore = playbackStore,
            playerSettings = playerSettings,
            watchDownloadSource = watchDownloadSource,
            httpClient = httpClient,
        )
        val sink = IosWatchPlaybackSink(
            audio = audio,
            playbackStore = playbackStore,
            playbackOutbox = playbackOutbox,
            playbackFlusher = playbackFlusher,
            listeningConflicts = listeningConflicts,
            sessionSender = sessionSender,
        )
        val bridge = IosWatchBridge(
            scope = scope,
            hostProvider = { IosWatchConnectivityRegistry.currentHost() },
            stager = IosWatchFileStager(),
            preparer = preparer,
            playbackSink = sink,
            activeProfileId = { session.profileId },
        )
        IosWatchConnectivityRegistry.attachReceiver(bridge)
        return IosWatchBridgeHandle(scope = scope, bridge = bridge)
    }

    @Provides
    @SingleIn(ProfileScope::class)
    internal fun watchBridge(handle: IosWatchBridgeHandle): WatchBridge = handle.bridge

    @Provides
    @IntoSet
    internal fun closeWatchBridge(handle: IosWatchBridgeHandle): ProfileCloser = ProfileCloser {
        handle.close()
    }
}
