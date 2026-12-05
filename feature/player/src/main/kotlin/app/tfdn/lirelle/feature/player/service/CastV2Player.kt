@file:OptIn(UnstableApi::class)

package app.tfdn.lirelle.feature.player.service

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import app.tfdn.lirelle.core.audio.cast.CastIdleReason
import app.tfdn.lirelle.core.audio.cast.CastLoadSpec
import app.tfdn.lirelle.core.audio.cast.CastMediaController
import app.tfdn.lirelle.core.audio.cast.CastMediaProxy
import app.tfdn.lirelle.core.audio.cast.CastMediaState
import app.tfdn.lirelle.core.audio.cast.CastSessionState
import app.tfdn.lirelle.core.audio.cast.CastTrack
import app.tfdn.lirelle.core.audio.cast.ProxyAsset
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val VolumeSteps = 100
private const val VolumeStepDelta = 0.05f
private const val UsPerMs = 1_000L
private const val CastMinSpeed = 0.5f
private const val CastMaxSpeed = 2.0f

private val RemoteDeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
    .setMinVolume(0)
    .setMaxVolume(VolumeSteps)
    .build()

private val CastCommands = Player.Commands.Builder().addAll(
    Player.COMMAND_PLAY_PAUSE,
    Player.COMMAND_PREPARE,
    Player.COMMAND_STOP,
    Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
    Player.COMMAND_SEEK_TO_MEDIA_ITEM,
    Player.COMMAND_SET_SPEED_AND_PITCH,
    Player.COMMAND_SET_VOLUME,
    Player.COMMAND_GET_VOLUME,
    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
    Player.COMMAND_GET_TIMELINE,
    Player.COMMAND_GET_METADATA,
    Player.COMMAND_GET_AUDIO_ATTRIBUTES,
    Player.COMMAND_SET_MEDIA_ITEM,
    Player.COMMAND_CHANGE_MEDIA_ITEMS,
    Player.COMMAND_GET_DEVICE_VOLUME,
    Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
    Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
    Player.COMMAND_RELEASE,
).build()

/** Initial playback snapshot handed to [CastV2Player] during a local → Cast handoff. */
data class CastPlayerSeed(
    val items: List<MediaItem>,
    val index: Int,
    val positionMs: Long,
    val playWhenReady: Boolean,
    val speed: Float,
)

/**
 * Media3 [SimpleBasePlayer] backed by a [CastMediaController] and [CastMediaProxy].
 *
 * Exposes `PLAYBACK_TYPE_REMOTE` so Android's `MediaSession` automatically routes hardware volume buttons
 * to the Chromecast receiver, while [BookNavigator], [ChapterPlayer], and [PlaybackSessionLoop] keep working
 * identically to local playback.
 */
@Suppress("TooManyFunctions") // All methods are SimpleBasePlayer overrides.
class CastV2Player(
    looper: Looper,
    private val controller: CastMediaController,
    private val proxy: CastMediaProxy,
    private val scope: CoroutineScope,
    private val monotonicMs: () -> Long,
    private val playlistProvider: () -> BookPlaylist?,
    seed: CastPlayerSeed,
    private val onTransportError: () -> Unit = {},
) : SimpleBasePlayer(looper) {
    private var mediaItems: List<MediaItem> = seed.items
    private var desiredPlayWhenReady: Boolean = seed.playWhenReady
    private var desiredSpeed: Float = seed.speed.coerceIn(CastMinSpeed, CastMaxSpeed)
    private var streamVolume: Float = 1f
    private var lastIndex: Int = seed.index.coerceIn(0, (seed.items.size - 1).coerceAtLeast(0))
    private var lastPositionMs: Long = seed.positionMs.coerceAtLeast(0L)
    private var observerJob: Job? = null

    init {
        observerJob = scope.launch {
            controller.state.collect { castState ->
                if (castState.mediaState == CastMediaState.Playing) desiredPlayWhenReady = true
                if (castState.mediaState == CastMediaState.Paused) desiredPlayWhenReady = false
                lastIndex = castState.currentItemIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
                lastPositionMs = castState.positionMs
                invalidateState()
            }
        }
    }

    override fun getState(): State {
        val cast = controller.state.value
        val items = buildCastPlaylistData(mediaItems, playlistProvider())
        val playbackState = mapCastPlaybackState(cast, items.size)
        val index = if (items.isEmpty()) 0 else cast.currentItemIndex.coerceIn(0, items.lastIndex)
        return State.Builder()
            .setAvailableCommands(CastCommands)
            .setPlaylist(items)
            .setCurrentMediaItemIndex(index)
            .setPlaybackState(playbackState)
            .setPlayWhenReady(desiredPlayWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackParameters(PlaybackParameters(desiredSpeed))
            .setVolume(streamVolume)
            .setDeviceInfo(RemoteDeviceInfo)
            .setDeviceVolume((cast.volume * VolumeSteps).roundToInt().coerceIn(0, VolumeSteps))
            .setIsDeviceMuted(cast.muted)
            .setContentPositionMs(
                PositionSupplier {
                    if (items.isEmpty()) 0L else cast.interpolatedPositionMs(monotonicMs()).coerceAtLeast(0L)
                },
            )
            .build()
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        desiredPlayWhenReady = playWhenReady
        launchCast {
            if (playWhenReady) controller.play() else controller.pause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val targetIndex = mediaItemIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
        val targetPos = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0L)
        val sameItem = targetIndex == lastIndex
        lastIndex = targetIndex
        lastPositionMs = targetPos
        launchCast {
            if (sameItem) {
                controller.seek(targetPos)
            } else {
                controller.jumpToItem(targetIndex, targetPos, autoplay = desiredPlayWhenReady)
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        desiredSpeed = playbackParameters.speed.coerceIn(CastMinSpeed, CastMaxSpeed)
        launchCast { controller.setPlaybackRate(desiredSpeed) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        this.mediaItems = mediaItems
        val safeIndex = if (mediaItems.isEmpty()) 0 else startIndex.coerceIn(0, mediaItems.lastIndex)
        val safePos = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs.coerceAtLeast(0L)
        lastIndex = safeIndex
        lastPositionMs = safePos
        if (mediaItems.isEmpty()) {
            launchCast { controller.stopMedia() }
        } else {
            val tracks = buildCastTracks(proxy, playlistProvider(), mediaItems)
            launchCast {
                controller.load(CastLoadSpec(tracks, safeIndex, safePos, desiredSpeed, desiredPlayWhenReady))
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        desiredPlayWhenReady = false
        launchCast { controller.stopMedia() }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetVolume(volume: Float, volumeOperationType: Int): ListenableFuture<*> {
        streamVolume = volume.coerceIn(0f, 1f)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
        val level = (deviceVolume / VolumeSteps.toFloat()).coerceIn(0f, 1f)
        launchCast { controller.setVolume(level = level) }
        return Futures.immediateVoidFuture()
    }

    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        val next = (controller.state.value.volume + VolumeStepDelta).coerceIn(0f, 1f)
        launchCast { controller.setVolume(level = next) }
        return Futures.immediateVoidFuture()
    }

    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
        val next = (controller.state.value.volume - VolumeStepDelta).coerceIn(0f, 1f)
        launchCast { controller.setVolume(level = next) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetDeviceMuted(muted: Boolean, flags: Int): ListenableFuture<*> {
        launchCast { controller.setVolume(muted = muted) }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        observerJob?.cancel()
        observerJob = null
        return Futures.immediateVoidFuture()
    }

    private fun launchCast(block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }.onFailure { error ->
                if (error is CancellationException) throw error
                onTransportError()
            }
        }
    }
}

private fun buildCastPlaylistData(
    mediaItems: List<MediaItem>,
    playlist: BookPlaylist?,
): List<SimpleBasePlayer.MediaItemData> {
    val assets = playlist?.assets
    return mediaItems.mapIndexed { index, item ->
        val durationMs = assets?.getOrNull(index)?.durationMs
        val durationUs = if (durationMs != null && durationMs > 0L) durationMs * UsPerMs else C.TIME_UNSET
        SimpleBasePlayer.MediaItemData.Builder(item.mediaId.ifEmpty { index.toString() })
            .setMediaItem(item)
            .setMediaMetadata(item.mediaMetadata)
            .setDurationUs(durationUs)
            .setIsSeekable(true)
            .build()
    }
}

private fun mapCastPlaybackState(cast: CastSessionState, itemCount: Int): Int = when {
    itemCount == 0 || !cast.connected -> Player.STATE_IDLE
    cast.mediaState == CastMediaState.Buffering -> Player.STATE_BUFFERING
    cast.mediaState == CastMediaState.Playing || cast.mediaState == CastMediaState.Paused -> Player.STATE_READY
    cast.idleReason == CastIdleReason.Finished && cast.currentItemIndex >= itemCount - 1 -> Player.STATE_ENDED
    else -> Player.STATE_IDLE
}

/**
 * Updates [proxy]'s catalog for [playlist] / [items] and returns the proxied [CastTrack] list for CastV2 `LOAD`.
 */
internal fun buildCastTracks(
    proxy: CastMediaProxy,
    playlist: BookPlaylist?,
    items: List<MediaItem>,
): List<CastTrack> {
    val assets = items.mapIndexed { index, item ->
        val remoteUrl = item.localConfiguration?.uri?.toString().orEmpty()
        val format = playlist?.assets?.getOrNull(index)?.format.orEmpty()
        val mime = guessAudioMime(format.ifBlank { remoteUrl })
        ProxyAsset(remoteUrl = remoteUrl, contentType = mime)
    }
    proxy.setCatalog(assets, playlist?.coverUrl ?: playlist?.artworkUrl)
    val cover = proxy.coverProxyUrl()
    return items.mapIndexed { index, item ->
        val meta = item.mediaMetadata
        val durationMs = playlist?.assets?.getOrNull(index)?.durationMs
        CastTrack(
            mediaUrl = proxy.assetUrl(index),
            contentType = assets[index].contentType,
            title = meta.title?.toString().orEmpty().ifEmpty { playlist?.manifest?.title.orEmpty() },
            subtitle = meta.artist?.toString(),
            coverUrl = cover,
            durationMs = durationMs,
        )
    }
}

private val AudioMimeByExt = mapOf(
    "mp3" to "audio/mpeg",
    "m4b" to "audio/mp4",
    "m4a" to "audio/mp4",
    "mp4" to "audio/mp4",
    "aac" to "audio/mp4",
    "ogg" to "audio/ogg",
    "opus" to "audio/ogg",
    "flac" to "audio/flac",
    "wav" to "audio/wav",
)

private fun guessAudioMime(formatOrUrl: String): String {
    val clean = formatOrUrl.substringBefore('?').lowercase()
    val ext = clean.substringAfterLast('.', clean)
    return AudioMimeByExt[ext] ?: "audio/mpeg"
}
