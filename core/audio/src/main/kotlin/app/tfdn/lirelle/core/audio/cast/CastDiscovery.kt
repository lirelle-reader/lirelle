package app.tfdn.lirelle.core.audio.cast

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val GoogleCastServiceType = "_googlecast._tcp."

/** Discovers CastV2 receivers on the local network while [start]ed. */
interface CastDiscovery {
    /** Discovered audio-capable receivers, sorted alphabetically by [CastDevice.friendlyName]. */
    val devices: StateFlow<List<CastDevice>>

    fun start()

    fun stop()
}

/**
 * [CastDiscovery] backed by Android's [NsdManager] (API 34+ `ServiceInfoCallback`).
 * Keeps no background discovery running when [stop]ped.
 */
class NsdCastDiscovery(context: Context) : CastDiscovery {
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    override val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private val lock = Any()
    private var executor: ExecutorService? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val serviceCallbacks = ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>()
    private val resolvedByService = ConcurrentHashMap<String, CastDevice>()

    override fun start() {
        synchronized(lock) {
            if (discoveryListener != null) return
            val exec = Executors.newSingleThreadExecutor()
            executor = exec
            val listener = createDiscoveryListener(exec)
            discoveryListener = listener
            runCatching {
                nsdManager.discoverServices(GoogleCastServiceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }.onFailure {
                discoveryListener = null
                exec.shutdownNow()
                executor = null
            }
        }
    }

    override fun stop() {
        synchronized(lock) {
            discoveryListener?.let { listener ->
                runCatching { nsdManager.stopServiceDiscovery(listener) }
            }
            discoveryListener = null
            serviceCallbacks.values.forEach { callback ->
                runCatching { nsdManager.unregisterServiceInfoCallback(callback) }
            }
            serviceCallbacks.clear()
            resolvedByService.clear()
            executor?.shutdownNow()
            executor = null
            _devices.value = emptyList()
        }
    }

    private fun createDiscoveryListener(exec: ExecutorService): NsdManager.DiscoveryListener =
        object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                val key = serviceInfo.serviceName ?: return
                if (serviceCallbacks.containsKey(key)) return
                val callback = createServiceCallback(key)
                if (serviceCallbacks.putIfAbsent(key, callback) == null) {
                    runCatching {
                        nsdManager.registerServiceInfoCallback(serviceInfo, exec, callback)
                    }.onFailure {
                        serviceCallbacks.remove(key)
                    }
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val key = serviceInfo.serviceName ?: return
                serviceCallbacks.remove(key)?.let { cb ->
                    runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                }
                if (resolvedByService.remove(key) != null) publishDevices()
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = stop()

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

    private fun createServiceCallback(serviceKey: String): NsdManager.ServiceInfoCallback =
        object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                serviceCallbacks.remove(serviceKey)
            }

            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                val address = serviceInfo.hostAddresses.firstOrNull { it is Inet4Address }
                    ?: serviceInfo.hostAddresses.firstOrNull()
                    ?: return
                val host = address.hostAddress ?: return
                val parsed = parseCastTxtRecord(host, serviceInfo.port, serviceInfo.attributes)
                if (parsed != null) {
                    resolvedByService[serviceKey] = parsed
                } else {
                    resolvedByService.remove(serviceKey)
                }
                publishDevices()
            }

            override fun onServiceLost() {
                if (resolvedByService.remove(serviceKey) != null) publishDevices()
            }

            override fun onServiceInfoCallbackUnregistered() = Unit
        }

    private fun publishDevices() {
        val unique = linkedMapOf<String, CastDevice>()
        for (device in resolvedByService.values) {
            unique[device.id] = device
        }
        _devices.value = unique.values.sortedBy { it.friendlyName.lowercase() }
    }
}
