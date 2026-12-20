@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.audio.playback

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.addPeriodicTimeObserverForInterval
import platform.AVFoundation.currentItem
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.removeTimeObserver
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.timeControlStatus
import platform.AVFoundation.volume
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_get_main_queue

private const val MinPlaybackRate = 0.5f
private const val MaxPlaybackRate = 3.0f
private const val DefaultTimescale = 600
private const val ObserverIntervalSeconds = 0.5
private const val MillisPerSecond = 1000.0
private const val HttpHeaderFieldsKey = "AVURLAssetHTTPHeaderFieldsKey"

/** Immutable snapshot of [IosAudioPlayer] state. */
data class IosPlaybackSnapshot(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long? = null,
    val rate: Float = 1f,
    val isLoaded: Boolean = false,
    val isBuffering: Boolean = false,
    val hasFailed: Boolean = false,
)

/**
 * `AVPlayer`-backed audiobook playback engine for iOS supporting local files and authenticated HTTP streams
 * (via `AVURLAssetHTTPHeaderFieldsKey`), playback rate control, seeking, end-of-item notification, and
 * periodic position observation.
 */
class IosAudioPlayer(
    private val player: AVPlayer = AVPlayer(),
    private val notificationCenter: NSNotificationCenter = NSNotificationCenter.defaultCenter,
) {
    private val mutableState = MutableStateFlow(IosPlaybackSnapshot())
    val state: StateFlow<IosPlaybackSnapshot> = mutableState.asStateFlow()

    private var desiredRate: Float = 1f
    private var timeObserver: Any? = null
    private var endObserver: NSObjectProtocol? = null

    /**
     * Loads [url] (either a `file://` URI, a local path starting with `/`, or an HTTP(S) URL) with optional
     * HTTP [headers], seeks to [startPositionMs], and starts playing immediately when [autoPlay] is true.
     * When [onItemEnded] is provided, it is invoked on the main queue when this item finishes playing.
     * Returns false when [url] cannot be parsed as a valid `NSURL`.
     */
    fun load(
        url: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        autoPlay: Boolean = false,
        onItemEnded: (() -> Unit)? = null,
    ): Boolean {
        val nsUrl = toNsUrl(url) ?: return false
        val options: Map<Any?, Any?>? = if (headers.isEmpty()) {
            null
        } else {
            val headerMap = mutableMapOf<Any?, Any?>()
            headers.forEach { (k, v) -> headerMap[k] = v }
            mapOf(HttpHeaderFieldsKey to headerMap)
        }
        val asset = AVURLAsset(uRL = nsUrl, options = options)
        val item = AVPlayerItem(asset = asset)
        removeEndObserver()
        player.pause()
        player.replaceCurrentItemWithPlayerItem(item)
        if (onItemEnded != null) {
            endObserver = notificationCenter.addObserverForName(
                name = AVPlayerItemDidPlayToEndTimeNotification,
                `object` = item,
                queue = NSOperationQueue.mainQueue,
            ) { _ ->
                onItemEnded()
            }
        }
        ensureTimeObserver()
        val clampedStart = startPositionMs.coerceAtLeast(0L)
        if (clampedStart > 0L) {
            player.seekToTime(CMTimeMakeWithSeconds(clampedStart / MillisPerSecond, DefaultTimescale))
        }
        mutableState.update {
            it.copy(
                isLoaded = true,
                positionMs = clampedStart,
                durationMs = readDurationMs(player),
                isPlaying = false,
                rate = desiredRate,
                isBuffering = autoPlay,
                hasFailed = false,
            )
        }
        if (autoPlay) play()
        return true
    }

    /** Starts or resumes playback at the configured [desiredRate]. */
    fun play() {
        if (player.currentItem == null) return
        player.play()
        player.rate = desiredRate
        val buffering = player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
        mutableState.update {
            it.copy(isPlaying = true, rate = desiredRate, isBuffering = buffering, hasFailed = false)
        }
    }

    /** Pauses playback while keeping the current item loaded. */
    fun pause() {
        player.pause()
        mutableState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    /** Seeks to [positionMs] within the current item. */
    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        player.seekToTime(CMTimeMakeWithSeconds(clamped / MillisPerSecond, DefaultTimescale))
        mutableState.update { it.copy(positionMs = clamped) }
    }

    /** Sets playback speed, clamped to `[0.5, 3.0]`, applying immediately when currently playing. */
    fun setRate(rate: Float) {
        desiredRate = rate.coerceIn(MinPlaybackRate, MaxPlaybackRate)
        if (mutableState.value.isPlaying) {
            player.rate = desiredRate
        }
        mutableState.update { it.copy(rate = desiredRate) }
    }

    /** Sets player output volume, clamped to `[0.0, 1.0]` (used for sleep timer fade-out). */
    fun setVolume(volume: Float) {
        player.volume = volume.coerceIn(0f, 1f)
    }

    /** Stops playback, unloads the current item, and resets state. */
    fun stop() {
        removeEndObserver()
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        mutableState.value = IosPlaybackSnapshot(rate = desiredRate)
    }

    /** Releases the periodic time observer, end-of-item observer, and unloads any active item. */
    fun close() {
        removeEndObserver()
        timeObserver?.let(player::removeTimeObserver)
        timeObserver = null
        stop()
    }

    private fun removeEndObserver() {
        endObserver?.let(notificationCenter::removeObserver)
        endObserver = null
    }

    private fun ensureTimeObserver() {
        if (timeObserver != null) return
        val interval = CMTimeMakeWithSeconds(ObserverIntervalSeconds, DefaultTimescale)
        timeObserver = player.addPeriodicTimeObserverForInterval(interval, queue = dispatch_get_main_queue()) { time ->
            val seconds = CMTimeGetSeconds(time)
            val posMs = if (seconds.isFinite() && seconds >= 0.0) (seconds * MillisPerSecond).toLong() else 0L
            val item = player.currentItem
            val failed = item?.status == AVPlayerItemStatusFailed
            val buffering = !failed &&
                player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
            mutableState.update {
                it.copy(
                    positionMs = posMs,
                    durationMs = readDurationMs(player) ?: it.durationMs,
                    isPlaying = !failed && player.rate > 0f,
                    isBuffering = buffering,
                    hasFailed = failed,
                )
            }
        }
    }
}

private fun readDurationMs(player: AVPlayer): Long? {
    val item = player.currentItem ?: return null
    val seconds = CMTimeGetSeconds(item.duration)
    return if (seconds.isFinite() && seconds > 0.0) (seconds * MillisPerSecond).toLong() else null
}

private fun toNsUrl(url: String): NSURL? = when {
    url.isBlank() -> null
    url.startsWith("/") -> NSURL.fileURLWithPath(url)
    else -> NSURL.URLWithString(url)?.takeIf { !it.scheme.isNullOrBlank() }
}
