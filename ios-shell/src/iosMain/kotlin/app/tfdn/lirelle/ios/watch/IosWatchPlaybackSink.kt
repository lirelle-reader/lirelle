package app.tfdn.lirelle.ios.watch

import app.tfdn.lirelle.core.audio.position.ListeningConflicts
import app.tfdn.lirelle.core.audio.position.ListeningSessionSender
import app.tfdn.lirelle.core.audio.position.LocalPlayback
import app.tfdn.lirelle.core.audio.position.PlaybackFlusher
import app.tfdn.lirelle.core.audio.position.PlaybackOutbox
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.position.followServer
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.watch.WatchListeningSession
import app.tfdn.lirelle.core.watch.WatchPlaybackSink
import app.tfdn.lirelle.core.watch.WatchProgressAckResult
import app.tfdn.lirelle.core.watch.WatchProgressUpdate
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Feeds offline Apple Watch playback updates and listening sessions into Lirelle's audio sync pipeline.
 */
@Suppress("LongParameterList") // Profile-scoped audio sync collaborators.
internal class IosWatchPlaybackSink(
    private val audio: AudioRepository,
    private val playbackStore: PlaybackStore,
    private val playbackOutbox: PlaybackOutbox,
    private val playbackFlusher: PlaybackFlusher,
    private val listeningConflicts: ListeningConflicts,
    private val sessionSender: ListeningSessionSender,
) : WatchPlaybackSink {

    private val ingestMutex = Mutex()

    override suspend fun ingest(
        updates: List<WatchProgressUpdate>,
        sessions: List<WatchListeningSession>,
    ): WatchProgressAckResult {
        val acceptedOps = updates.mapNotNull { ingestUpdate(it) }
        if (acceptedOps.isNotEmpty()) {
            playbackFlusher.settle()
        }
        val acceptedSessions = sessions.mapNotNull { ingestSession(it) }
        return WatchProgressAckResult(
            acceptedOperationIds = acceptedOps,
            acceptedSessionIds = acceptedSessions,
        )
    }

    private suspend fun ingestUpdate(update: WatchProgressUpdate): String? = ingestMutex.withLock {
        val bookId = BookId(update.bookId)
        val updateAt = Instant.fromEpochMilliseconds(update.recordedAtEpochMs)
        val existing = playbackStore.get(bookId)
        if (existing != null && existing.at > updateAt) {
            return@withLock update.operationId
        }
        val serverState = (audio.playbackState(bookId) as? ApiResult.Success)?.value
        if (serverState != null) {
            val serverCapturedAt = serverState.capturedAt
            if (serverCapturedAt != null && serverCapturedAt > updateAt) {
                return@withLock update.operationId
            }
        }
        val manifest = (audio.manifest(bookId) as? ApiResult.Success)?.value
        val asset = manifest?.assets?.getOrNull(update.trackIndex) ?: manifest?.assets?.firstOrNull()
        if (manifest == null || asset == null) return@withLock null
        val latest = playbackStore.get(bookId)
        if (latest != null && latest.at > updateAt) {
            return@withLock update.operationId
        }
        val local = LocalPlayback(
            bookId = bookId,
            assetId = asset.assetId,
            positionMs = update.trackPositionMs,
            bookTimeMs = update.bookPositionMs,
            at = updateAt,
            operationId = update.operationId,
            baseVersion = serverState?.version ?: playbackStore.knownVersion(bookId),
            contentVersion = manifest.contentVersion,
        )
        playbackStore.put(local)
        playbackOutbox.enqueue(local)
        if (serverState != null) {
            listeningConflicts.followServer(bookId, serverState.version)
        }
        return@withLock update.operationId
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
            (watchSession.endPositionMs.coerceIn(0L, it) * PercentScale) / it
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
