package app.tfdn.lirelle.core.audio.cast

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.util.concurrent.Executor

private const val GoogleCastServiceType = "_googlecast._tcp."
private val DirectExecutor = Executor { runnable -> runnable.run() }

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
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val serviceCallbacks = PlatformConcurrentMap<String, NsdManager.ServiceInfoCallback>()
    private val resolvedByService = PlatformConcurrentMap<String, CastDevice>()

    override fun start() {
        synchronized(lock) {
            if (discoveryListener != null) return
            val listener = createDiscoveryListener()
            discoveryListener = listener
            runCatching {
                nsdManager.discoverServices(GoogleCastServiceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }.onFailure {
                discoveryListener = null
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
            _devices.value = emptyList()
        }
    }

    private fun createDiscoveryListener(): NsdManager.DiscoveryListener =
        object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                val key = serviceInfo.serviceName ?: return
                synchronized(lock) {
                    // A late callback from a discovery already stopped must not register anything.
                    if (discoveryListener !== this || key in serviceCallbacks) return
                    val callback = createServiceCallback(key)
                    serviceCallbacks[key] = callback
                    runCatching {
                        nsdManager.registerServiceInfoCallback(serviceInfo, DirectExecutor, callback)
                    }.onFailure {
                        serviceCallbacks.remove(key)
                    }
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val key = serviceInfo.serviceName ?: return
                synchronized(lock) {
                    if (discoveryListener !== this) return
                    serviceCallbacks.remove(key)?.let { cb ->
                        runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                    }
                    if (resolvedByService.remove(key) != null) publishDevices()
                }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = stop()

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

    private fun createServiceCallback(serviceKey: String): NsdManager.ServiceInfoCallback =
        object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                synchronized(lock) { serviceCallbacks.remove(serviceKey, this) }
            }

            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                val address = serviceInfo.hostAddresses.firstOrNull { it is Inet4Address }
                    ?: serviceInfo.hostAddresses.firstOrNull()
                    ?: return
                val host = address.hostAddress ?: return
                val parsed = parseCastTxtRecord(host, serviceInfo.port, serviceInfo.attributes)
                synchronized(lock) {
                    // Only the callback currently registered for this service may publish it.
                    if (serviceCallbacks[serviceKey] !== this) return
                    if (parsed != null) {
                        resolvedByService[serviceKey] = parsed
                    } else {
                        resolvedByService.remove(serviceKey)
                    }
                    publishDevices()
                }
            }

            override fun onServiceLost() {
                synchronized(lock) {
                    if (serviceCallbacks[serviceKey] !== this) return
                    if (resolvedByService.remove(serviceKey) != null) publishDevices()
                }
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
