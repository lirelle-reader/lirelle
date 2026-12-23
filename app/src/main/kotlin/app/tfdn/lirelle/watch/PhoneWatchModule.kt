package app.tfdn.lirelle.watch

import android.content.Context
import android.os.Build
import app.tfdn.lirelle.BuildConfig
import app.tfdn.lirelle.core.audio.position.ListeningSessionSender
import app.tfdn.lirelle.core.audio.position.LocalPlayback
import app.tfdn.lirelle.core.audio.position.PlaybackFlusher
import app.tfdn.lirelle.core.audio.position.PlaybackOutbox
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.core.watch.DefaultWatchBridge
import app.tfdn.lirelle.core.watch.RfcommWatchTransport
import app.tfdn.lirelle.core.watch.WatchBridge
import app.tfdn.lirelle.core.watch.WatchListeningSession
import app.tfdn.lirelle.core.watch.WatchLocalRelay
import app.tfdn.lirelle.core.watch.WatchPlaybackSink
import app.tfdn.lirelle.core.watch.WatchProgressAckResult
import app.tfdn.lirelle.core.watch.WatchProgressUpdate
import app.tfdn.lirelle.core.watch.resolveWifiIpv4Address
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Feeds offline watch playback updates and listening sessions into Lirelle's audio sync outbox. */
@Inject
internal class PhoneWatchPlaybackSink(
    private val audio: AudioRepository,
    private val playbackStore: PlaybackStore,
    private val playbackOutbox: PlaybackOutbox,
    private val playbackFlusher: PlaybackFlusher,
    private val sessionSender: ListeningSessionSender,
) : WatchPlaybackSink {

    override suspend fun ingest(
        updates: List<WatchProgressUpdate>,
        sessions: List<WatchListeningSession>,
    ): WatchProgressAckResult {
        val acceptedOps = updates.mapNotNull { ingestUpdate(it) }
        if (acceptedOps.isNotEmpty()) {
            playbackFlusher.kick(urgent = true)
        }
        val acceptedSessions = sessions.mapNotNull { ingestSession(it) }
        return WatchProgressAckResult(acceptedOperationIds = acceptedOps, acceptedSessionIds = acceptedSessions)
    }

    private suspend fun ingestUpdate(update: WatchProgressUpdate): String? {
        val bookId = BookId(update.bookId)
        val manifest = (audio.manifest(bookId) as? ApiResult.Success)?.value
        val asset = manifest?.assets?.getOrNull(update.trackIndex) ?: manifest?.assets?.firstOrNull()
        if (manifest == null || asset == null) return null
        val local = LocalPlayback(
            bookId = bookId,
            assetId = asset.assetId,
            positionMs = update.trackPositionMs,
            bookTimeMs = update.bookPositionMs,
            at = Instant.fromEpochMilliseconds(update.recordedAtEpochMs),
            operationId = update.operationId,
            baseVersion = playbackStore.knownVersion(bookId),
            contentVersion = manifest.contentVersion,
        )
        playbackStore.put(local)
        playbackOutbox.enqueue(local)
        return update.operationId
    }

    private suspend fun ingestSession(watchSession: WatchListeningSession): String? {
        val bookId = BookId(watchSession.bookId)
        val manifest = (audio.manifest(bookId) as? ApiResult.Success)?.value
        val fileId = manifest?.assets?.firstOrNull()?.fileId ?: return null
        val totalMs = manifest.totalDurationMs.takeIf { it > 0L }
        val progressDelta = totalMs?.let {
            ((watchSession.endPositionMs - watchSession.startPositionMs).coerceAtLeast(0L) * PercentScale) / it
        }
        val endPercent = totalMs?.let {
            ((watchSession.endPositionMs.coerceIn(0L, it)) * PercentScale) / it
        }
        sessionSender.send(
            bookId = bookId,
            fileId = fileId,
            report = ReadingSessionReport(
                sessionId = watchSession.sessionId,
                startedAt = Instant.fromEpochMilliseconds(watchSession.startedAtEpochMs),
                endedAt = Instant.fromEpochMilliseconds(watchSession.endedAtEpochMs),
                activeSeconds = (watchSession.durationMs / MillisPerSecond).toInt().coerceAtLeast(1),
                progressDelta = progressDelta,
                endPercent = endPercent,
            ),
        )
        return watchSession.sessionId
    }

    private companion object {
        const val MillisPerSecond = 1000L
        const val PercentScale = 100.0
    }
}

/** Exposes the open profile's [WatchBridge] to [ViewModelScope]. */
@ContributesTo(ProfileScope::class)
interface WatchProfileEntry {
    fun watchBridge(): WatchBridge
}

/** Provides the open profile's [WatchBridge] to ViewModels on Android. */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object PhoneWatchViewModelBridge {
    @Provides
    fun watchBridge(current: CurrentProfile): WatchBridge =
        current.entry<WatchProfileEntry>().watchBridge()
}

/** Wires the Android FOSS [WatchBridge] into each open profile's Metro DI graph. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object PhoneWatchModule {

    @Provides
    @SingleIn(ProfileScope::class)
    internal fun watchBridge(
        context: Context,
        session: ProfileSession,
        preparer: PhoneWatchBookPreparer,
        sink: PhoneWatchPlaybackSink,
    ): WatchBridge = DefaultWatchBridge(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        transport = RfcommWatchTransport(context),
        relay = WatchLocalRelay(hostProvider = { resolveWifiIpv4Address(context) }),
        preparer = preparer,
        playbackSink = sink,
        activeProfileId = { session.profileId },
        phoneName = Build.MODEL.orEmpty().ifBlank { "Android" },
        appVersion = BuildConfig.VERSION_NAME,
    ).also { it.refreshPairedDevice() }

    private val WearCompanionPackages = listOf(
        "com.google.android.wearable.app",
        "com.google.android.apps.wear.companion",
        "com.samsung.android.app.watchmanager",
    )

    /** Whether a Wear OS companion app is installed on this Android device. */
    fun hasWearCompanionInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return WearCompanionPackages.any { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }
}
