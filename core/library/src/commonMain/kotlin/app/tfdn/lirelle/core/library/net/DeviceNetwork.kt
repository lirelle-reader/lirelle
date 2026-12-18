package app.tfdn.lirelle.core.library.net

import kotlinx.coroutines.flow.StateFlow

/**
 * @property online the device has a network that reaches the internet.
 * @property unmetered that network is not a metered one.
 * @property localNetwork the active network is Wi-Fi or Ethernet (where LAN devices like Chromecast can live).
 */
data class NetworkState(
    val online: Boolean,
    val unmetered: Boolean,
    val localNetwork: Boolean = false,
)

/**
 * The app's one network observer: whether the device has a network, and an unmetered one, from the system's
 * default network. It watches for as long as the process lives.
 */
expect class DeviceNetwork {
    val state: StateFlow<NetworkState>

    /** [state]'s `online`, on its own. */
    val online: StateFlow<Boolean>

    /** [state]'s `unmetered`, as it is now. */
    val unmetered: Boolean
}
