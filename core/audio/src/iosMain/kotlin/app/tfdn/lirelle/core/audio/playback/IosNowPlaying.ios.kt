@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.audio.playback

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSNumber
import platform.Foundation.create
import platform.MediaPlayer.MPChangePlaybackPositionCommandEvent
import platform.MediaPlayer.MPMediaItemArtwork
import platform.MediaPlayer.MPMediaItemPropertyAlbumTitle
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyArtwork
import platform.MediaPlayer.MPMediaItemPropertyPlaybackDuration
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyElapsedPlaybackTime
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommand
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandHandlerStatusCommandFailed
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess
import platform.MediaPlayer.MPSkipIntervalCommandEvent
import platform.UIKit.UIImage

private const val MillisPerSecond = 1000.0

/** Metadata published to iOS Lock Screen, Control Center, and CarPlay via `MPNowPlayingInfoCenter`. */
data class NowPlayingMetadata(
    val title: String,
    val chapterTitle: String? = null,
    val artist: String? = null,
    val durationMs: Long? = null,
    val positionMs: Long = 0L,
    val playbackRate: Float = 0f,
    val artworkBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NowPlayingMetadata) return false
        return title == other.title &&
            chapterTitle == other.chapterTitle &&
            artist == other.artist &&
            durationMs == other.durationMs &&
            positionMs == other.positionMs &&
            playbackRate == other.playbackRate &&
            artworkBytes.contentEquals(other.artworkBytes)
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + (chapterTitle?.hashCode() ?: 0)
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + (durationMs?.hashCode() ?: 0)
        result = 31 * result + positionMs.hashCode()
        result = 31 * result + playbackRate.hashCode()
        result = 31 * result + (artworkBytes?.contentHashCode() ?: 0)
        return result
    }
}

/** Remote control callbacks triggered from Lock Screen, AirPods, Control Center, and CarPlay. */
data class RemoteCommandHandlers(
    val skipBackwardSeconds: Int = 15,
    val skipForwardSeconds: Int = 30,
    val onPlay: () -> Unit,
    val onPause: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSkipBackward: ((seconds: Double) -> Unit)? = null,
    val onSkipForward: ((seconds: Double) -> Unit)? = null,
    val onSeekToMs: ((positionMs: Long) -> Unit)? = null,
    val onNextChapter: (() -> Unit)? = null,
    val onPreviousChapter: (() -> Unit)? = null,
)

/**
 * Publishes playback metadata to `MPNowPlayingInfoCenter` and wires `MPRemoteCommandCenter` targets.
 */
class IosNowPlaying(
    private val infoCenter: MPNowPlayingInfoCenter = MPNowPlayingInfoCenter.defaultCenter(),
    private val commandCenter: MPRemoteCommandCenter = MPRemoteCommandCenter.sharedCommandCenter(),
) {
    private val registeredTargets = mutableListOf<Pair<MPRemoteCommand, Any>>()

    /** Updates the system Now Playing dictionary from [metadata]. */
    fun update(metadata: NowPlayingMetadata) {
        val info = mutableMapOf<Any?, Any?>()
        info[MPMediaItemPropertyTitle] = metadata.title
        metadata.chapterTitle?.takeIf { it.isNotBlank() }?.let { info[MPMediaItemPropertyAlbumTitle] = it }
        metadata.artist?.takeIf { it.isNotBlank() }?.let { info[MPMediaItemPropertyArtist] = it }
        metadata.durationMs?.takeIf { it >= 0L }?.let {
            info[MPMediaItemPropertyPlaybackDuration] = it / MillisPerSecond
        }
        info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = metadata.positionMs.coerceAtLeast(0L) / MillisPerSecond
        info[MPNowPlayingInfoPropertyPlaybackRate] = metadata.playbackRate.toDouble()
        metadata.artworkBytes?.let(::decodeArtwork)?.let { info[MPMediaItemPropertyArtwork] = it }
        infoCenter.nowPlayingInfo = info
    }

    /** Clears Now Playing metadata from the system surfaces. */
    fun clear() {
        infoCenter.nowPlayingInfo = null
    }

    /** Registers remote command handlers for Lock Screen, headphones, and Control Center. */
    fun bindCommands(handlers: RemoteCommandHandlers) {
        unbindCommands()
        register(commandCenter.playCommand) {
            handlers.onPlay()
            MPRemoteCommandHandlerStatusSuccess
        }
        register(commandCenter.pauseCommand) {
            handlers.onPause()
            MPRemoteCommandHandlerStatusSuccess
        }
        register(commandCenter.togglePlayPauseCommand) {
            handlers.onTogglePlayPause()
            MPRemoteCommandHandlerStatusSuccess
        }
        val skipBackward = handlers.onSkipBackward
        commandCenter.skipBackwardCommand.enabled = skipBackward != null
        if (skipBackward != null) {
            commandCenter.skipBackwardCommand.preferredIntervals =
                listOf(NSNumber(int = handlers.skipBackwardSeconds))
            register(commandCenter.skipBackwardCommand) { event ->
                val interval = (event as? MPSkipIntervalCommandEvent)?.interval
                    ?: handlers.skipBackwardSeconds.toDouble()
                skipBackward(interval)
                MPRemoteCommandHandlerStatusSuccess
            }
        }
        val skipForward = handlers.onSkipForward
        commandCenter.skipForwardCommand.enabled = skipForward != null
        if (skipForward != null) {
            commandCenter.skipForwardCommand.preferredIntervals =
                listOf(NSNumber(int = handlers.skipForwardSeconds))
            register(commandCenter.skipForwardCommand) { event ->
                val interval = (event as? MPSkipIntervalCommandEvent)?.interval
                    ?: handlers.skipForwardSeconds.toDouble()
                skipForward(interval)
                MPRemoteCommandHandlerStatusSuccess
            }
        }
        val seekToMs = handlers.onSeekToMs
        commandCenter.changePlaybackPositionCommand.enabled = seekToMs != null
        if (seekToMs != null) {
            register(commandCenter.changePlaybackPositionCommand) { event ->
                val positionEvent = event as? MPChangePlaybackPositionCommandEvent
                    ?: return@register MPRemoteCommandHandlerStatusCommandFailed
                seekToMs((positionEvent.positionTime * MillisPerSecond).toLong().coerceAtLeast(0L))
                MPRemoteCommandHandlerStatusSuccess
            }
        }
        bindOptionalTrackCommand(commandCenter.nextTrackCommand, handlers.onNextChapter)
        bindOptionalTrackCommand(commandCenter.previousTrackCommand, handlers.onPreviousChapter)
    }

    /** Removes all previously registered `MPRemoteCommandCenter` targets and disables them. */
    fun unbindCommands() {
        for ((command, target) in registeredTargets) {
            command.removeTarget(target)
            command.enabled = false
        }
        registeredTargets.clear()
    }

    private fun bindOptionalTrackCommand(command: MPRemoteCommand, action: (() -> Unit)?) {
        command.enabled = action != null
        if (action != null) {
            register(command) {
                action()
                MPRemoteCommandHandlerStatusSuccess
            }
        }
    }

    private fun register(command: MPRemoteCommand, block: (platform.MediaPlayer.MPRemoteCommandEvent?) -> Long) {
        command.enabled = true
        val target = command.addTargetWithHandler(block)
        registeredTargets += command to target
    }

    private fun decodeArtwork(bytes: ByteArray): MPMediaItemArtwork? {
        if (bytes.isEmpty()) return null
        val nsData = bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
        }
        val image = UIImage.imageWithData(nsData) ?: return null
        return MPMediaItemArtwork(boundsSize = image.size) { image }
    }
}
