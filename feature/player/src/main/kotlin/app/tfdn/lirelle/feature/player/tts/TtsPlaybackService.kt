package app.tfdn.lirelle.feature.player.tts

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.app.ServiceCompat
import androidx.media3.common.util.UnstableApi
import app.tfdn.lirelle.core.session.profile.openEntryOrNull
import app.tfdn.lirelle.feature.player.R
import app.tfdn.lirelle.feature.player.di.PlayerProfileEntry
import app.tfdn.lirelle.feature.player.di.PlayerReceiverEntry
import app.tfdn.lirelle.feature.player.service.sessionCovers
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground service keeping server-side captioned TTS playing while the EPUB reader is closed or
 * the screen is locked, exposing a platform [MediaSession] + [Notification.MediaStyle] so Android's
 * system media controls (notification shade, lock screen, and headset buttons) drive playback.
 */
@SuppressLint("MissingOnPlayFromSearch") // TTS is not an Android Auto voice-search service.
@Suppress("TooManyFunctions") // Android foreground service + MediaSession + artwork loading.
class TtsPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var artworkUrl: String? = null
    private var artworkBitmap: Bitmap? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        mediaSession = MediaSession(this, "LirelleTts").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        val c = currentController() ?: return
                        if (c.state.value?.status != TtsStatus.Playing) c.playPause()
                    }

                    override fun onPause() {
                        val c = currentController() ?: return
                        if (c.state.value?.status == TtsStatus.Playing) c.playPause()
                    }

                    override fun onSkipToNext() {
                        currentController()?.nextBlock()
                    }

                    override fun onSkipToPrevious() {
                        currentController()?.previousBlock()
                    }

                    override fun onStop() {
                        currentController()?.stop()
                        stopSelf()
                    }
                },
            )
            isActive = true
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        artworkUrl = null
        artworkBitmap = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = currentController()
        when (intent?.action) {
            ActionPlayPause -> controller?.playPause()
            ActionPrev -> controller?.previousBlock()
            ActionNext -> controller?.nextBlock()
            ActionStop -> {
                controller?.stop()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val state = controller?.state?.value
        if (state == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val subtitle = subtitleFor(state)
        maybeLoadArtwork(state.coverUrl)
        updateMediaSession(state, subtitle)
        val notification = buildNotification(state, subtitle)
        ServiceCompat.startForeground(
            this,
            NotificationId,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        return START_NOT_STICKY
    }

    @OptIn(UnstableApi::class)
    private fun maybeLoadArtwork(url: String?) {
        if (url == artworkUrl) return
        artworkUrl = url
        artworkBitmap = null
        if (url.isNullOrBlank()) return
        val entry = runCatching {
            EntryPointAccessors.fromApplication(applicationContext, PlayerReceiverEntry::class.java)
                .currentProfile()
                .openEntryOrNull<PlayerProfileEntry>()
                ?.entry
        }.getOrNull() ?: return
        val loader = entry.playbackParts().streams.sessionCovers(applicationContext)
        serviceScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { loader.loadBitmap(Uri.parse(url)).get() }.getOrNull()
            } ?: return@launch
            if (artworkUrl != url) return@launch
            artworkBitmap = bitmap
            val latest = currentController()?.state?.value ?: return@launch
            val sub = subtitleFor(latest)
            updateMediaSession(latest, sub)
            getSystemService(NotificationManager::class.java)
                ?.notify(NotificationId, buildNotification(latest, sub))
        }
    }

    private fun currentController(): TtsController? = runCatching {
        EntryPointAccessors.fromApplication(applicationContext, PlayerReceiverEntry::class.java)
            .currentProfile()
            .openEntryOrNull<PlayerProfileEntry>()
            ?.entry
            ?.ttsController()
    }.getOrNull()

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            ChannelId,
            getString(R.string.tts_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun subtitleFor(state: TtsSessionState): String = when (state.status) {
        TtsStatus.Loading -> getString(R.string.tts_status_synthesizing)
        TtsStatus.Error -> getString(R.string.tts_error_unavailable)
        TtsStatus.Playing, TtsStatus.Paused -> state.voiceName?.let {
            getString(R.string.tts_mini_subtitle_voice, it)
        } ?: getString(R.string.tts_mini_subtitle)
    }

    private fun updateMediaSession(state: TtsSessionState, subtitle: String) {
        val session = mediaSession ?: return
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, state.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
        artworkBitmap?.let { metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
        session.setMetadata(metadata.build())
        val playbackState = when (state.status) {
            TtsStatus.Playing -> PlaybackState.STATE_PLAYING
            TtsStatus.Paused -> PlaybackState.STATE_PAUSED
            TtsStatus.Loading -> PlaybackState.STATE_BUFFERING
            TtsStatus.Error -> PlaybackState.STATE_ERROR
        }
        val speed = if (state.status == TtsStatus.Playing) state.speed.toFloat() else 0f
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(MediaActions)
                .setState(playbackState, PlaybackState.PLAYBACK_POSITION_UNKNOWN, speed)
                .build(),
        )
    }

    private fun buildNotification(state: TtsSessionState, subtitle: String): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPending = launchIntent?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val playPauseLabel = getString(
            if (state.status == TtsStatus.Playing) R.string.player_pause else R.string.player_play,
        )
        val playPauseIcon = if (state.status == TtsStatus.Playing) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val style = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { style.setMediaSession(it) }

        val builder = Notification.Builder(this, ChannelId)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(state.title)
            .setContentText(subtitle)
            .setContentIntent(contentPending)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(state.status == TtsStatus.Playing || state.status == TtsStatus.Loading)
            .setOnlyAlertOnce(true)
            .setStyle(style)
        artworkBitmap?.let { builder.setLargeIcon(it) }
        return builder
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                    getString(R.string.tts_action_prev),
                    actionPending(ActionPrev, RequestPrev),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, playPauseIcon),
                    playPauseLabel,
                    actionPending(ActionPlayPause, RequestPlayPause),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_next),
                    getString(R.string.tts_action_next),
                    actionPending(ActionNext, RequestNext),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    getString(R.string.tts_action_stop),
                    actionPending(ActionStop, RequestStop),
                ).build(),
            )
            .build()
    }

    private fun actionPending(action: String, code: Int): PendingIntent {
        val intent = Intent(this, TtsPlaybackService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getService(this, code, intent, flags)
    }

    companion object {
        private const val ChannelId = "tts_playback"
        private const val NotificationId = 4109
        private const val RequestPrev = 1
        private const val RequestPlayPause = 2
        private const val RequestNext = 3
        private const val RequestStop = 4
        private const val MediaActions =
            PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_STOP
        const val ActionUpdate = "app.tfdn.lirelle.tts.UPDATE"
        private const val ActionPlayPause = "app.tfdn.lirelle.tts.PLAY_PAUSE"
        private const val ActionPrev = "app.tfdn.lirelle.tts.PREV"
        private const val ActionNext = "app.tfdn.lirelle.tts.NEXT"
        private const val ActionStop = "app.tfdn.lirelle.tts.STOP"
    }
}
