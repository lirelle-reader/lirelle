package app.tfdn.lirelle.wear.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.IBinder
import app.tfdn.lirelle.wear.R

/**
 * Foreground `dataSync` service that requests high-bandwidth Wi-Fi while the watch downloads audiobooks
 * directly from BookOrbit (`watch-downloads`) or the phone's local relay, releasing Wi-Fi immediately on stop.
 */
class WatchDownloadService : Service() {

    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        startForeground(NotificationId, buildNotification())
        requestHighBandwidthWifi()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseHighBandwidthWifi()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun requestHighBandwidthWifi() {
        if (wifiCallback != null) return
        val connectivity = getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                connectivity.bindProcessToNetwork(network)
            }

            override fun onLost(network: Network) {
                connectivity.bindProcessToNetwork(null)
            }
        }
        wifiCallback = callback
        try {
            connectivity.requestNetwork(request, callback)
        } catch (_: SecurityException) {
            wifiCallback = null
        }
    }

    private fun releaseHighBandwidthWifi() {
        val connectivity = getSystemService(ConnectivityManager::class.java) ?: return
        connectivity.bindProcessToNetwork(null)
        wifiCallback?.let { cb ->
            try {
                connectivity.unregisterNetworkCallback(cb)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            }
        }
        wifiCallback = null
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            ChannelId,
            getString(R.string.wear_download_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification =
        Notification.Builder(this, ChannelId)
            .setContentTitle(getString(R.string.wear_download_notification_title))
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .build()

    companion object {
        private const val ChannelId = "lirelle_wear_downloads"
        private const val NotificationId = 4101

        fun start(context: Context): Boolean = try {
            context.startForegroundService(Intent(context, WatchDownloadService::class.java))
            true
        } catch (_: IllegalStateException) {
            // Wear OS 5+ blocks startForegroundService() when the watch screen is off / backgrounded;
            // the download still proceeds and high-bandwidth Wi-Fi is requested directly by WatchAppContainer.
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WatchDownloadService::class.java))
        }
    }
}
