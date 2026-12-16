package app.tfdn.lirelle.feature.player.tts

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

private const val MillisPerSecond = 1000.0

/** Plays synthesized TTS audio clips with audio focus and position reporting. */
interface TtsAudioEngine {
    fun play(audioBytes: ByteArray, format: String, onCompleted: () -> Unit, onError: () -> Unit)

    fun playPreview(audioBytes: ByteArray, onDone: () -> Unit)

    fun stopPreview() = Unit

    fun setOnExternalPause(listener: (() -> Unit)?) = Unit

    fun pause()

    fun resume()

    fun stop()

    fun currentPositionSec(): Double

    fun release()
}

/** Manages the foreground notification service while TTS is active. */
interface TtsServiceHost {
    fun update(state: TtsSessionState?)
}

/** Media3 ExoPlayer implementation with speech AudioAttributes, AudioFocus, and network wake lock. */
internal class ExoTtsAudioEngine(private val context: Context) : TtsAudioEngine {

    private var player: ExoPlayer? = null
    private var previewPlayer: ExoPlayer? = null
    private var completedCallback: (() -> Unit)? = null
    private var errorCallback: (() -> Unit)? = null
    private var externalPauseCallback: (() -> Unit)? = null
    private var resumeMainAfterPreview = false

    override fun setOnExternalPause(listener: (() -> Unit)?) {
        externalPauseCallback = listener
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        return ExoPlayer.Builder(context)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also { exo ->
                exo.addListener(
                    object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) {
                                completedCallback?.invoke()
                            }
                        }

                        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                            val externalLoss = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                            if (!playWhenReady && externalLoss) {
                                resumeMainAfterPreview = false
                                externalPauseCallback?.invoke()
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            errorCallback?.invoke()
                        }
                    },
                )
                player = exo
            }
    }

    override fun play(audioBytes: ByteArray, format: String, onCompleted: () -> Unit, onError: () -> Unit) {
        resumeMainAfterPreview = false
        val safeExt = format.filter { it.isLetterOrDigit() }.ifEmpty { "mp3" }
        val file = File(context.cacheDir, "tts_current.$safeExt")
        file.writeBytes(audioBytes)
        completedCallback = onCompleted
        errorCallback = onError
        val exo = ensurePlayer()
        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        exo.prepare()
        exo.playWhenReady = true
    }

    override fun playPreview(audioBytes: ByteArray, onDone: () -> Unit) {
        val replacingPreview = previewPlayer != null
        previewPlayer?.release()
        previewPlayer = null
        if (!replacingPreview) {
            resumeMainAfterPreview = player?.playWhenReady == true
        }
        if (resumeMainAfterPreview) player?.playWhenReady = false
        val file = File(context.cacheDir, "tts_preview.mp3")
        file.writeBytes(audioBytes)
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        var finished = false
        val finish = {
            if (!finished) {
                finished = true
                previewPlayer?.release()
                previewPlayer = null
                val shouldResume = resumeMainAfterPreview
                resumeMainAfterPreview = false
                if (shouldResume) player?.playWhenReady = true
                onDone()
            }
        }
        previewPlayer = ExoPlayer.Builder(context)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ false)
            .build()
            .also { exo ->
                exo.addListener(
                    object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) finish()
                        }

                        override fun onPlayerError(error: PlaybackException) = finish()
                    },
                )
                exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                exo.prepare()
                exo.playWhenReady = true
            }
    }

    override fun stopPreview() {
        previewPlayer?.release()
        previewPlayer = null
        resumeMainAfterPreview = false
    }

    override fun pause() {
        resumeMainAfterPreview = false
        player?.playWhenReady = false
    }

    override fun resume() {
        player?.playWhenReady = true
    }

    override fun stop() {
        resumeMainAfterPreview = false
        completedCallback = null
        errorCallback = null
        player?.stop()
        player?.clearMediaItems()
    }

    override fun currentPositionSec(): Double = (player?.currentPosition ?: 0L) / MillisPerSecond

    override fun release() {
        resumeMainAfterPreview = false
        completedCallback = null
        errorCallback = null
        externalPauseCallback = null
        player?.release()
        player = null
        previewPlayer?.release()
        previewPlayer = null
    }
}

/** Starts, updates, or stops [TtsPlaybackService] based on [TtsSessionState]. */
internal class AndroidTtsServiceHost(private val context: Context) : TtsServiceHost {
    private var running = false

    override fun update(state: TtsSessionState?) {
        if (state == null) {
            if (running) {
                running = false
                context.stopService(Intent(context, TtsPlaybackService::class.java))
            }
            return
        }
        val intent = Intent(context, TtsPlaybackService::class.java).apply {
            action = TtsPlaybackService.ActionUpdate
        }
        if (!running) {
            running = true
            runCatching { ContextCompat.startForegroundService(context, intent) }
        } else {
            runCatching { context.startService(intent) }
        }
    }
}
