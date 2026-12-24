package app.tfdn.lirelle.wear.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.tfdn.lirelle.core.watch.WatchBookManifest
import app.tfdn.lirelle.core.watch.WatchChapter
import app.tfdn.lirelle.core.watch.WatchListeningSession
import app.tfdn.lirelle.core.watch.WatchProgressUpdate
import app.tfdn.lirelle.wear.storage.WatchLibraryStore
import app.tfdn.lirelle.wear.storage.WatchProgressOutbox
import java.io.File
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Sleep timer mode on the Wear OS standalone player. */
sealed interface WatchSleepTimer {
    data object Off : WatchSleepTimer
    data class Countdown(val remainingSeconds: Long) : WatchSleepTimer
    data object EndOfChapter : WatchSleepTimer
}

/** UI-ready snapshot of the Wear OS standalone audio player. */
data class WatchPlayerUiState(
    val manifest: WatchBookManifest? = null,
    val isPlaying: Boolean = false,
    val bookPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val currentChapterIndex: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val sleepTimer: WatchSleepTimer = WatchSleepTimer.Off,
) {
    val currentChapter: WatchChapter?
        get() = manifest?.chapters?.getOrNull(currentChapterIndex)
}

/**
 * Controls standalone offline playback via Media3 [MediaController], manages chapters, speed, sleep timer,
 * and persists offline progress & listening sessions into [WatchProgressOutbox].
 */
@OptIn(ExperimentalUuidApi::class)
class WatchPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val store: WatchLibraryStore,
    private val outbox: WatchProgressOutbox,
    private val onProgressRecorded: suspend () -> Unit,
) {
    private val _state = MutableStateFlow(WatchPlayerUiState())
    val state: StateFlow<WatchPlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var tickerJob: Job? = null
    private var trackOffsetsMs: LongArray = LongArray(0)
    private var sessionStartEpochMs: Long? = null
    private var sessionStartPositionMs: Long = 0L
    private var lastOutboxFlushMs: Long = 0L

    fun openBook(profileId: String, bookId: String) {
        val manifest = store.readManifest(profileId, bookId) ?: return
        val stored = store.books.value.firstOrNull { it.profileId == profileId && it.bookId == bookId }
        val startPosMs = stored?.positionMs ?: manifest.initialPositionMs
        val bookDir = store.bookDirectory(profileId, bookId)
        val offsets = LongArray(manifest.tracks.size)
        var acc = 0L
        manifest.tracks.forEachIndexed { idx, track ->
            offsets[idx] = acc
            acc += track.durationMs
        }
        trackOffsetsMs = offsets

        val items = manifest.tracks.map { track ->
            val file = File(bookDir.toString(), track.filename)
            MediaItem.Builder()
                .setUri(Uri.fromFile(file))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(manifest.title)
                        .setArtist(manifest.authors.joinToString(", "))
                        .build(),
                )
                .build()
        }
        val (trackIdx, trackPos) = resolveTrackPosition(offsets, startPosMs)
        val totalDuration = manifest.tracks.sumOf { it.durationMs }
        _state.value = WatchPlayerUiState(
            manifest = manifest,
            isPlaying = true,
            bookPositionMs = startPosMs,
            durationMs = totalDuration,
            currentChapterIndex = chapterIndexFor(manifest.chapters, startPosMs),
            playbackSpeed = manifest.playbackSpeed,
        )

        withController { ctrl ->
            ctrl.setMediaItems(items, trackIdx, trackPos)
            ctrl.setPlaybackSpeed(manifest.playbackSpeed)
            ctrl.prepare()
            ctrl.play()
            startTicker()
        }
    }

    fun togglePlayPause() {
        val ctrl = controller ?: return
        if (ctrl.isPlaying) {
            ctrl.pause()
            recordProgress(finished = false, flushSession = true)
        } else {
            ctrl.play()
            if (sessionStartEpochMs == null) {
                sessionStartEpochMs = System.currentTimeMillis()
                sessionStartPositionMs = _state.value.bookPositionMs
            }
            startTicker()
        }
    }

    fun skip(forward: Boolean) {
        val manifest = _state.value.manifest
        val deltaMs = if (forward) {
            (manifest?.skipForwardSeconds ?: DefaultSkipForwardSeconds) * MillisPerSecond
        } else {
            -(manifest?.skipBackSeconds ?: DefaultSkipBackSeconds) * MillisPerSecond
        }
        val target = (_state.value.bookPositionMs + deltaMs).coerceIn(0L, _state.value.durationMs)
        seekToBookPosition(target)
    }

    fun seekToChapter(chapterIndex: Int) {
        val chapter = _state.value.manifest?.chapters?.getOrNull(chapterIndex) ?: return
        seekToBookPosition(chapter.startMs)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(MinSpeed, MaxSpeed)
        controller?.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun setSleepTimer(timer: WatchSleepTimer) {
        _state.update { it.copy(sleepTimer = timer) }
    }

    private fun seekToBookPosition(bookPositionMs: Long) {
        val ctrl = controller ?: return
        val (trackIdx, trackPos) = resolveTrackPosition(trackOffsetsMs, bookPositionMs)
        ctrl.seekTo(trackIdx, trackPos)
        _state.update { current ->
            current.copy(
                bookPositionMs = bookPositionMs,
                currentChapterIndex = chapterIndexFor(current.manifest?.chapters.orEmpty(), bookPositionMs),
            )
        }
        recordProgress(finished = false, flushSession = false)
    }

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let {
            action(it)
            return
        }
        val token = SessionToken(context, ComponentName(context, WatchPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                val ctrl = runCatching { future.get() }.getOrNull() ?: return@addListener
                controller = ctrl
                ctrl.addListener(playerListener)
                action(ctrl)
            },
            context.mainExecutor,
        )
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                if (sessionStartEpochMs == null) {
                    sessionStartEpochMs = System.currentTimeMillis()
                    sessionStartPositionMs = _state.value.bookPositionMs
                }
            } else {
                recordProgress(finished = false, flushSession = true)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                recordProgress(finished = true, flushSession = true)
            }
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (controller != null && _state.value.manifest != null) {
                delay(TickIntervalMs)
                val ctrl = controller
                val manifest = _state.value.manifest
                if (ctrl != null && manifest != null) {
                    val trackIdx = ctrl.currentMediaItemIndex.coerceIn(0, (trackOffsetsMs.size - 1).coerceAtLeast(0))
                    val bookPos = (trackOffsetsMs.getOrNull(trackIdx) ?: 0L) + ctrl.currentPosition.coerceAtLeast(0L)
                    val nextChapter = chapterIndexFor(manifest.chapters, bookPos)
                    val prevChapter = _state.value.currentChapterIndex
                    val timer = advanceSleepTimer(_state.value.sleepTimer, ctrl.isPlaying, prevChapter != nextChapter)
                    if (timer == null) {
                        ctrl.pause()
                        _state.update { it.copy(sleepTimer = WatchSleepTimer.Off, isPlaying = false) }
                        recordProgress(finished = false, flushSession = true)
                    } else {
                        _state.update {
                            it.copy(
                                bookPositionMs = bookPos,
                                currentChapterIndex = nextChapter,
                                sleepTimer = timer,
                                isPlaying = ctrl.isPlaying,
                            )
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (ctrl.isPlaying && now - lastOutboxFlushMs >= OutboxPersistIntervalMs) {
                        lastOutboxFlushMs = now
                        recordProgress(finished = false, flushSession = false)
                    }
                }
            }
        }
    }

    private fun recordProgress(finished: Boolean, flushSession: Boolean) {
        val manifest = _state.value.manifest ?: return
        val ctrl = controller
        val trackIdx = ctrl?.currentMediaItemIndex ?: 0
        val trackPos = ctrl?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val bookPos = _state.value.bookPositionMs
        val now = System.currentTimeMillis()
        store.updatePosition(manifest.profileId, manifest.bookId, bookPos, now)
        outbox.enqueueUpdate(
            WatchProgressUpdate(
                operationId = Uuid.random().toString(),
                profileId = manifest.profileId,
                bookId = manifest.bookId,
                trackIndex = trackIdx,
                trackPositionMs = trackPos,
                bookPositionMs = bookPos,
                recordedAtEpochMs = now,
                finished = finished,
            ),
        )
        if (flushSession) {
            val started = sessionStartEpochMs
            sessionStartEpochMs = null
            if (started != null && now - started >= MinSessionDurationMs) {
                outbox.enqueueSession(
                    WatchListeningSession(
                        sessionId = Uuid.random().toString(),
                        profileId = manifest.profileId,
                        bookId = manifest.bookId,
                        startedAtEpochMs = started,
                        endedAtEpochMs = now,
                        durationMs = now - started,
                        startPositionMs = sessionStartPositionMs,
                        endPositionMs = bookPos,
                    ),
                )
            }
            scope.launch { onProgressRecorded() }
        }
    }

    companion object {
        private const val DefaultSkipBackSeconds = 15
        private const val DefaultSkipForwardSeconds = 30
        private const val MillisPerSecond = 1000L
        private const val TickIntervalMs = 1000L
        private const val OutboxPersistIntervalMs = 30_000L
        private const val MinSessionDurationMs = 15_000L
        private const val MinSpeed = 0.5f
        private const val MaxSpeed = 3.0f
    }
}

private fun advanceSleepTimer(
    current: WatchSleepTimer,
    isPlaying: Boolean,
    chapterChanged: Boolean,
): WatchSleepTimer? {
    if (!isPlaying) return current
    return when (current) {
        WatchSleepTimer.Off -> WatchSleepTimer.Off
        WatchSleepTimer.EndOfChapter -> if (chapterChanged) null else current
        is WatchSleepTimer.Countdown -> {
            val next = current.remainingSeconds - 1L
            if (next <= 0L) null else WatchSleepTimer.Countdown(next)
        }
    }
}

internal fun resolveTrackPosition(offsets: LongArray, bookPositionMs: Long): Pair<Int, Long> {
    if (offsets.isEmpty()) return 0 to bookPositionMs.coerceAtLeast(0L)
    var idx = 0
    for (i in offsets.indices) {
        if (offsets[i] <= bookPositionMs) idx = i else break
    }
    return idx to (bookPositionMs - offsets[idx]).coerceAtLeast(0L)
}

internal fun chapterIndexFor(chapters: List<WatchChapter>, positionMs: Long): Int {
    if (chapters.isEmpty()) return 0
    val idx = chapters.indexOfLast { it.startMs <= positionMs }
    return idx.coerceAtLeast(0)
}
