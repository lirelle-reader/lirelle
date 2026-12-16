package app.tfdn.lirelle.feature.player.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.feature.player.R
import app.tfdn.lirelle.feature.player.di.PlayerProfileEntry
import app.tfdn.lirelle.feature.player.di.PlayerReceiverEntry
import dagger.hilt.android.EntryPointAccessors

/**
 * Foreground service keeping server-side captioned TTS playing while the EPUB reader is closed or
 * the screen is off, with Play/Pause, Previous, Next, and Stop notification controls.
 */
class TtsPlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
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
        val notification = buildNotification(state)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NotificationId, notification, fgsType)
        return START_NOT_STICKY
    }

    private fun currentController(): TtsController? = runCatching {
        val profile = EntryPointAccessors.fromApplication(applicationContext, PlayerReceiverEntry::class.java)
            .currentProfile()
        profile.entry<PlayerProfileEntry>().ttsController()
    }.getOrNull()

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            ChannelId,
            getString(R.string.tts_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: TtsSessionState): Notification {
        val subtitle = when (state.status) {
            TtsStatus.Loading -> getString(R.string.tts_status_synthesizing)
            TtsStatus.Error -> getString(R.string.tts_error_unavailable)
            TtsStatus.Playing, TtsStatus.Paused -> state.voiceName?.let {
                getString(R.string.tts_mini_subtitle_voice, it)
            } ?: getString(R.string.tts_mini_subtitle)
        }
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
        return NotificationCompat.Builder(this, ChannelId)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(state.title)
            .setContentText(subtitle)
            .setContentIntent(contentPending)
            .setOngoing(state.status == TtsStatus.Playing || state.status == TtsStatus.Loading)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_media_previous,
                getString(R.string.tts_action_prev),
                actionPending(ActionPrev, RequestPrev),
            )
            .addAction(playPauseIcon, playPauseLabel, actionPending(ActionPlayPause, RequestPlayPause))
            .addAction(
                android.R.drawable.ic_media_next,
                getString(R.string.tts_action_next),
                actionPending(ActionNext, RequestNext),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.tts_action_stop),
                actionPending(ActionStop, RequestStop),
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
        const val ActionUpdate = "app.tfdn.lirelle.tts.UPDATE"
        private const val ActionPlayPause = "app.tfdn.lirelle.tts.PLAY_PAUSE"
        private const val ActionPrev = "app.tfdn.lirelle.tts.PREV"
        private const val ActionNext = "app.tfdn.lirelle.tts.NEXT"
        private const val ActionStop = "app.tfdn.lirelle.tts.STOP"
    }
}
