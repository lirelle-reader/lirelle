package app.tfdn.lirelle.wear

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.StatFs
import app.tfdn.lirelle.core.network.formatPlatformUserAgent
import app.tfdn.lirelle.core.network.newPublicClient
import app.tfdn.lirelle.core.watch.RfcommWatchTransport
import app.tfdn.lirelle.wear.download.WatchDownloadEngine
import app.tfdn.lirelle.wear.download.WatchDownloadService
import app.tfdn.lirelle.wear.playback.WatchPlayerController
import app.tfdn.lirelle.wear.storage.WatchLibraryStore
import app.tfdn.lirelle.wear.storage.WatchProgressOutbox
import app.tfdn.lirelle.wear.sync.WatchSyncController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okio.IOException
import okio.Path.Companion.toOkioPath

/** Application entry point for the standalone Wear OS companion app. */
class LirelleWearApplication : Application() {

    lateinit var container: WatchAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = WatchAppContainer(this)
        container.startBackgroundSync()
    }
}

/** Lightweight manual DI container for `:wear` (keeps the watch APK small and startup fast). */
class WatchAppContainer(private val app: Application) {

    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val watchRoot = app.filesDir.resolve("watch").toOkioPath()

    val store: WatchLibraryStore = WatchLibraryStore(watchRoot)
    val outbox: WatchProgressOutbox = WatchProgressOutbox(watchRoot)
    val transport: RfcommWatchTransport = RfcommWatchTransport(app)

    private val httpClient = newPublicClient(
        formatPlatformUserAgent(
            version = BuildConfig.VERSION_NAME,
            platformName = "WearOS",
            platformRelease = Build.VERSION.RELEASE.orEmpty(),
            model = Build.MODEL.orEmpty(),
        ),
    )

    val syncController: WatchSyncController

    val downloadEngine: WatchDownloadEngine = WatchDownloadEngine(
        httpClient = httpClient,
        store = store,
        rfcommFetcher = { transferId, fileIndex, isCover, offset ->
            syncController.fetchRfcommChunk(transferId, fileIndex, isCover, offset)
        },
    )

    val playerController: WatchPlayerController

    init {
        syncController = WatchSyncController(
            scope = scope,
            store = store,
            outbox = outbox,
            downloadEngine = downloadEngine,
            deviceName = Build.MODEL ?: "Wear OS",
            appVersion = BuildConfig.VERSION_NAME,
            freeStorageBytes = ::freeStorageBytes,
        )
        playerController = WatchPlayerController(
            context = app,
            scope = scope,
            store = store,
            outbox = outbox,
            onProgressRecorded = { syncController.flushOutboxIfConnected() },
        )
    }

    private val wifiLock = Any()
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    fun freeStorageBytes(): Long = try {
        StatFs(app.filesDir.absolutePath).availableBytes
    } catch (_: IllegalArgumentException) {
        0L
    }

    private fun acquireHighBandwidthWifi() {
        val connectivity = app.getSystemService(ConnectivityManager::class.java) ?: return
        synchronized(wifiLock) {
            if (wifiCallback != null) return
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    synchronized(wifiLock) {
                        if (wifiCallback !== this) return
                        connectivity.bindProcessToNetwork(network)
                    }
                }

                override fun onLost(network: Network) {
                    synchronized(wifiLock) {
                        if (wifiCallback !== this) return
                        connectivity.bindProcessToNetwork(null)
                    }
                }
            }
            wifiCallback = callback
            try {
                connectivity.requestNetwork(request, callback)
            } catch (_: SecurityException) {
                wifiCallback = null
            }
        }
    }

    private fun releaseHighBandwidthWifi() {
        val connectivity = app.getSystemService(ConnectivityManager::class.java) ?: return
        synchronized(wifiLock) {
            val cb = wifiCallback
            wifiCallback = null
            if (cb != null) {
                try {
                    connectivity.unregisterNetworkCallback(cb)
                } catch (_: IllegalArgumentException) {
                    // Already unregistered.
                }
            }
            connectivity.bindProcessToNetwork(null)
        }
    }

    fun startBackgroundSync() {
        scope.launch(Dispatchers.IO) {
            while (true) {
                if (!transport.hasPermission()) {
                    kotlinx.coroutines.delay(RetryListenDelayMs)
                    continue
                }
                try {
                    val session = transport.acceptIncoming()
                    syncController.runSession(session)
                } catch (_: IOException) {
                    kotlinx.coroutines.delay(RetryListenDelayMs)
                }
            }
        }
        scope.launch {
            syncController.activeTransfers
                .map { it.isNotEmpty() }
                .distinctUntilChanged()
                .collect { active ->
                    if (active) {
                        acquireHighBandwidthWifi()
                        WatchDownloadService.start(app)
                    } else {
                        WatchDownloadService.stop(app)
                        releaseHighBandwidthWifi()
                    }
                }
        }
    }

    /** Initiates a manual sync connection to the first paired phone when tapped in watch UI. */
    fun syncWithPhoneNow() {
        scope.launch(Dispatchers.IO) {
            if (!transport.hasPermission()) return@launch
            val phone = transport.bondedWatches().firstOrNull() ?: return@launch
            try {
                val session = transport.connect(phone.address)
                syncController.runSession(session)
            } catch (_: IOException) {
                // Phone out of range.
            }
        }
    }

    private companion object {
        const val RetryListenDelayMs = 5_000L
    }
}
