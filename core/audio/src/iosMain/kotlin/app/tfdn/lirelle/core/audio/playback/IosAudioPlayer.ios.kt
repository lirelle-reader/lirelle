@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.audio.playback

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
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
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSURL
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
)

/**
 * `AVPlayer`-backed audiobook playback engine for iOS supporting local files and authenticated HTTP streams
 * (via `AVURLAssetHTTPHeaderFieldsKey`), playback rate control, seeking, and periodic position observation.
 */
class IosAudioPlayer(
    private val player: AVPlayer = AVPlayer(),
) {
    private val mutableState = MutableStateFlow(IosPlaybackSnapshot())
    val state: StateFlow<IosPlaybackSnapshot> = mutableState.asStateFlow()

    private var desiredRate: Float = 1f
    private var timeObserver: Any? = null

    /**
     * Loads [url] (either a `file://` URI, a local path starting with `/`, or an HTTP(S) URL) with optional
     * HTTP [headers], seeks to [startPositionMs], and starts playing immediately when [autoPlay] is true.
     * Returns false when [url] cannot be parsed as a valid `NSURL`.
     */
    fun load(
        url: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        autoPlay: Boolean = false,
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
        player.pause()
        player.replaceCurrentItemWithPlayerItem(item)
        ensureTimeObserver()
        val clampedStart = startPositionMs.coerceAtLeast(0L)
        if (clampedStart > 0L) {
            player.seekToTime(CMTimeMakeWithSeconds(clampedStart / MillisPerSecond, DefaultTimescale))
        }
        mutableState.update {
            it.copy(
                isLoaded = true,
                positionMs = clampedStart,
                durationMs = readDurationMs(),
                isPlaying = false,
                rate = desiredRate,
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
        mutableState.update { it.copy(isPlaying = true, rate = desiredRate) }
    }

    /** Pauses playback while keeping the current item loaded. */
    fun pause() {
        player.pause()
        mutableState.update { it.copy(isPlaying = false) }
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

    /** Stops playback, unloads the current item, and resets state. */
    fun stop() {
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        mutableState.value = IosPlaybackSnapshot(rate = desiredRate)
    }

    /** Releases the periodic time observer and unloads any active item. */
    fun close() {
        timeObserver?.let(player::removeTimeObserver)
        timeObserver = null
        stop()
    }

    private fun ensureTimeObserver() {
        if (timeObserver != null) return
        val interval = CMTimeMakeWithSeconds(ObserverIntervalSeconds, DefaultTimescale)
        timeObserver = player.addPeriodicTimeObserverForInterval(interval, queue = dispatch_get_main_queue()) { time ->
            val seconds = CMTimeGetSeconds(time)
            val posMs = if (seconds.isFinite() && seconds >= 0.0) (seconds * MillisPerSecond).toLong() else 0L
            mutableState.update {
                it.copy(
                    positionMs = posMs,
                    durationMs = readDurationMs() ?: it.durationMs,
                    isPlaying = player.rate > 0f,
                )
            }
        }
    }

    private fun readDurationMs(): Long? {
        val item = player.currentItem ?: return null
        val seconds = CMTimeGetSeconds(item.duration)
        return if (seconds.isFinite() && seconds > 0.0) (seconds * MillisPerSecond).toLong() else null
    }

    private fun toNsUrl(url: String): NSURL? = when {
        url.isBlank() -> null
        url.startsWith("/") -> NSURL.fileURLWithPath(url)
        else -> NSURL.URLWithString(url)?.takeIf { !it.scheme.isNullOrBlank() }
    }
}
