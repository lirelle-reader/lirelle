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
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusUnknown
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.addPeriodicTimeObserverForInterval
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.forwardPlaybackEndTime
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
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSTimer
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

private const val MinPlaybackRate = 0.5f
private const val MaxPlaybackRate = 3.0f
private const val DefaultTimescale = 600
private const val ObserverIntervalSeconds = 0.5
private const val MillisPerSecond = 1000.0
private const val HttpHeaderFieldsKey = "AVURLAssetHTTPHeaderFieldsKey"
private const val FileSchemePrefix = "file://"
private const val TempAudioLinkDir = "lirelle-audio"
private const val DefaultAudioExtension = "m4a"
private val KnownAudioExtensions = setOf(
    "m4b",
    "m4a",
    "mp3",
    "mp4",
    "aac",
    "flac",
    "wav",
    "aiff",
    "aif",
    "caf",
    "ogg",
    "opus",
)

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
    private val itemObservers = mutableListOf<NSObjectProtocol>()
    private var statusTimer: NSTimer? = null
    private var activeTempLinkPath: String? = null
    private var activeClipStartMs: Long = 0L
    private var activeClipEndMs: Long? = null

    /**
     * Loads [url] (either a `file://` URI, a local path starting with `/`, or an HTTP(S) URL) with optional
     * HTTP [headers], seeks to [startPositionMs], and starts playing immediately when [autoPlay] is true.
     * When [url] points to a local file whose extension is not recognized by `AVURLAsset` (such as `.audio`
     * or extensionless download names), a temporary hard link (falling back to a symlink) using
     * [fileExtensionHint] (e.g. `m4b`, `mp3`) is created so `mediaserverd` can open it inside the iOS sandbox.
     * When [onItemEnded] is provided, it is invoked on the main queue when this item finishes playing.
     * Returns false when [url] cannot be parsed as a valid `NSURL`.
     */
    @Suppress("LongParameterList")
    fun load(
        url: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        autoPlay: Boolean = false,
        fileExtensionHint: String? = null,
        clipStartMs: Long = 0L,
        clipEndMs: Long? = null,
        onItemEnded: (() -> Unit)? = null,
    ): Boolean {
        val resolved = resolvePlayableUrl(url, fileExtensionHint) ?: return false
        removeTempLink(activeTempLinkPath)
        activeTempLinkPath = resolved.tempLinkPath
        activeClipStartMs = clipStartMs.coerceAtLeast(0L)
        activeClipEndMs = clipEndMs?.takeIf { it > activeClipStartMs }
        val item = buildPlayerItem(resolved.nsUrl, headers, activeClipEndMs)
        clearObservers(notificationCenter, itemObservers)
        setStatusPolling(false)
        player.pause()
        player.replaceCurrentItemWithPlayerItem(item)
        attachItemObservers(notificationCenter, itemObservers, item, onItemEnded) {
            setStatusPolling(false)
            mutableState.update { it.copy(isPlaying = false, isBuffering = false, hasFailed = true) }
        }
        if (timeObserver == null) {
            val interval = CMTimeMakeWithSeconds(ObserverIntervalSeconds, DefaultTimescale)
            timeObserver = player.addPeriodicTimeObserverForInterval(interval, dispatch_get_main_queue()) { time ->
                val seconds = CMTimeGetSeconds(time)
                val rawMs = if (seconds.isFinite() && seconds >= 0.0) (seconds * MillisPerSecond).toLong() else 0L
                val posMs = clampRelativePosition(rawMs - activeClipStartMs, activeClipStartMs, activeClipEndMs)
                if (!syncPlayerSnapshot(player, mutableState, activeClipStartMs, activeClipEndMs, posMs)) {
                    setStatusPolling(false)
                }
            }
        }
        val clampedStart = clampRelativePosition(startPositionMs, activeClipStartMs, activeClipEndMs)
        val absoluteStartMs = activeClipStartMs + clampedStart
        if (absoluteStartMs > 0L) {
            player.seekToTime(CMTimeMakeWithSeconds(absoluteStartMs / MillisPerSecond, DefaultTimescale))
        }
        val clipDuration = activeClipEndMs?.let { it - activeClipStartMs }
        mutableState.update {
            it.copy(
                isLoaded = true,
                positionMs = clampedStart,
                durationMs = clipDuration ?: readDurationMs(player),
                isPlaying = false,
                rate = desiredRate,
                isBuffering = autoPlay,
                hasFailed = false,
            )
        }
        if (autoPlay) play()
        return true
    }

    /**
     * Reads the live playback position directly from `AVPlayer.currentTime()` (relative to any active clip
     * start), falling back to [state]'s last observed `positionMs` when the player has no valid time.
     */
    fun currentPositionMs(): Long {
        if (player.currentItem == null) return mutableState.value.positionMs
        val seconds = CMTimeGetSeconds(player.currentTime())
        if (!seconds.isFinite() || seconds < 0.0) return mutableState.value.positionMs
        val rawMs = (seconds * MillisPerSecond).toLong()
        return clampRelativePosition(rawMs - activeClipStartMs, activeClipStartMs, activeClipEndMs)
    }

    /** Starts or resumes playback at the configured [desiredRate]. */
    fun play() {
        val item = player.currentItem ?: return
        if (item.status == AVPlayerItemStatusFailed) {
            mutableState.update { it.copy(isPlaying = false, isBuffering = false, hasFailed = true) }
            return
        }
        player.play()
        player.rate = desiredRate
        val buffering = player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
        mutableState.update {
            it.copy(isPlaying = true, rate = desiredRate, isBuffering = buffering, hasFailed = false)
        }
        if (buffering || item.status == AVPlayerItemStatusUnknown) {
            setStatusPolling(true)
        }
    }

    /** Pauses playback while keeping the current item loaded. */
    fun pause() {
        setStatusPolling(false)
        player.pause()
        mutableState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    /** Seeks to [positionMs] within the current item (or active clip segment). */
    fun seekTo(positionMs: Long) {
        val clamped = clampRelativePosition(positionMs, activeClipStartMs, activeClipEndMs)
        val absoluteMs = activeClipStartMs + clamped
        player.seekToTime(CMTimeMakeWithSeconds(absoluteMs / MillisPerSecond, DefaultTimescale))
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
        setStatusPolling(false)
        clearObservers(notificationCenter, itemObservers)
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        removeTempLink(activeTempLinkPath)
        activeTempLinkPath = null
        activeClipStartMs = 0L
        activeClipEndMs = null
        mutableState.value = IosPlaybackSnapshot(rate = desiredRate)
    }

    /** Releases the periodic time observer, item observers, temp symlinks, and unloads any active item. */
    fun close() {
        setStatusPolling(false)
        clearObservers(notificationCenter, itemObservers)
        timeObserver?.let(player::removeTimeObserver)
        timeObserver = null
        stop()
    }

    private fun setStatusPolling(active: Boolean) {
        dispatch_async(dispatch_get_main_queue()) {
            if (!active) {
                statusTimer?.invalidate()
                statusTimer = null
            } else if (statusTimer == null && player.currentItem != null) {
                val timer = NSTimer.timerWithTimeInterval(ObserverIntervalSeconds, repeats = true) { _ ->
                    if (!syncPlayerSnapshot(player, mutableState, activeClipStartMs, activeClipEndMs)) {
                        setStatusPolling(false)
                    }
                }
                NSRunLoop.mainRunLoop.addTimer(timer, forMode = NSRunLoopCommonModes)
                statusTimer = timer
            }
        }
    }
}

private fun buildPlayerItem(url: NSURL, headers: Map<String, String>, clipEndMs: Long?): AVPlayerItem {
    val options: Map<Any?, Any?>? = if (headers.isEmpty()) {
        null
    } else {
        val headerMap = mutableMapOf<Any?, Any?>()
        headers.forEach { (k, v) -> headerMap[k] = v }
        mapOf(HttpHeaderFieldsKey to headerMap)
    }
    val item = AVPlayerItem(asset = AVURLAsset(uRL = url, options = options))
    clipEndMs?.let { endMs ->
        item.forwardPlaybackEndTime = CMTimeMakeWithSeconds(endMs / MillisPerSecond, DefaultTimescale)
    }
    return item
}

private fun attachItemObservers(
    center: NSNotificationCenter,
    observers: MutableList<NSObjectProtocol>,
    item: AVPlayerItem,
    onItemEnded: (() -> Unit)?,
    onItemFailed: () -> Unit,
) {
    if (onItemEnded != null) {
        observers += center.addObserverForName(
            name = AVPlayerItemDidPlayToEndTimeNotification,
            `object` = item,
            queue = NSOperationQueue.mainQueue,
        ) { _ -> onItemEnded() }
    }
    observers += center.addObserverForName(
        name = AVPlayerItemFailedToPlayToEndTimeNotification,
        `object` = item,
        queue = NSOperationQueue.mainQueue,
    ) { _ -> onItemFailed() }
}

/** Updates [state] from [player]; returns true while status polling should remain active. */
private fun syncPlayerSnapshot(
    player: AVPlayer,
    state: MutableStateFlow<IosPlaybackSnapshot>,
    clipStartMs: Long,
    clipEndMs: Long?,
    explicitPositionMs: Long? = null,
): Boolean {
    val item = player.currentItem ?: return false
    val posMs = explicitPositionMs ?: run {
        val seconds = CMTimeGetSeconds(player.currentTime())
        if (seconds.isFinite() && seconds >= 0.0) {
            clampRelativePosition((seconds * MillisPerSecond).toLong() - clipStartMs, clipStartMs, clipEndMs)
        } else {
            null
        }
    }
    val clipDuration = clipEndMs?.let { (it - clipStartMs).coerceAtLeast(0L) }
    val failed = item.status == AVPlayerItemStatusFailed
    val buffering = !failed &&
        player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
    state.update {
        it.copy(
            positionMs = posMs ?: it.positionMs,
            durationMs = clipDuration ?: readDurationMs(player) ?: it.durationMs,
            isPlaying = !failed && player.rate > 0f,
            isBuffering = buffering,
            hasFailed = failed,
        )
    }
    return !failed && (buffering || item.status == AVPlayerItemStatusUnknown)
}

private fun clampRelativePosition(relativeMs: Long, clipStartMs: Long, clipEndMs: Long?): Long {
    val clamped = relativeMs.coerceAtLeast(0L)
    val maxDuration = clipEndMs?.let { (it - clipStartMs).coerceAtLeast(0L) }
    return if (maxDuration != null) clamped.coerceAtMost(maxDuration) else clamped
}

private fun clearObservers(center: NSNotificationCenter, observers: MutableList<NSObjectProtocol>) {
    observers.forEach(center::removeObserver)
    observers.clear()
}

private fun removeTempLink(path: String?) {
    if (path != null) NSFileManager.defaultManager.removeItemAtPath(path, error = null)
}

private data class PlayableUrl(val nsUrl: NSURL, val tempLinkPath: String? = null)

private fun resolvePlayableUrl(url: String, fileExtensionHint: String?): PlayableUrl? {
    if (url.isBlank()) return null
    val localPath = when {
        url.startsWith("/") -> url
        url.startsWith(FileSchemePrefix) -> NSURL.URLWithString(url)?.path ?: url.removePrefix(FileSchemePrefix)
        else -> null
    }
    return if (localPath != null) {
        val currentExt = localPath.substringAfterLast('/', "").substringAfterLast('.', "").lowercase()
        val linkPath = if (currentExt in KnownAudioExtensions) {
            null
        } else {
            createTempAudioLink(localPath, normalizeAudioExtension(fileExtensionHint))
        }
        PlayableUrl(NSURL.fileURLWithPath(linkPath ?: localPath), tempLinkPath = linkPath)
    } else {
        NSURL.URLWithString(url)?.takeIf { !it.scheme.isNullOrBlank() }?.let(::PlayableUrl)
    }
}

internal fun normalizeAudioExtension(hint: String?): String {
    val clean = hint?.trim()?.trimStart('.')?.lowercase().orEmpty()
    if (clean in KnownAudioExtensions) return clean
    return when {
        "m4b" in clean -> "m4b"
        "m4a" in clean || "mp4" in clean -> "m4a"
        "mpeg" in clean || "mp3" in clean -> "mp3"
        "flac" in clean -> "flac"
        "aac" in clean -> "aac"
        "opus" in clean -> "opus"
        "ogg" in clean -> "ogg"
        "wav" in clean -> "wav"
        else -> DefaultAudioExtension
    }
}

/**
 * Creates a temporary hard link (0-copy on APFS, readable by out-of-process `mediaserverd` without
 * cross-directory symlink sandbox denial) with [extension], falling back to a symbolic link if needed.
 */
private fun createTempAudioLink(targetPath: String, extension: String): String? {
    val fileManager = NSFileManager.defaultManager
    val dirPath = NSTemporaryDirectory().trimEnd('/') + "/" + TempAudioLinkDir
    fileManager.createDirectoryAtPath(
        path = dirPath,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    val linkPath = "$dirPath/${NSUUID.UUID().UUIDString}.$extension"
    val linked = fileManager.linkItemAtPath(srcPath = targetPath, toPath = linkPath, error = null) ||
        fileManager.createSymbolicLinkAtPath(path = linkPath, withDestinationPath = targetPath, error = null)
    return if (linked) linkPath else null
}

private fun readDurationMs(player: AVPlayer): Long? {
    val item = player.currentItem ?: return null
    val seconds = CMTimeGetSeconds(item.duration)
    return if (seconds.isFinite() && seconds > 0.0) (seconds * MillisPerSecond).toLong() else null
}
