@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.library.net

import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_queue_create

@Inject
@SingleIn(AppScope::class)
actual class DeviceNetwork() {
    private val mutableState = MutableStateFlow(NetworkState(online = true, unmetered = true))
    private val mutableOnline = MutableStateFlow(true)
    private val monitor = nw_path_monitor_create()

    actual val state: StateFlow<NetworkState> = mutableState.asStateFlow()

    actual val online: StateFlow<Boolean> = mutableOnline.asStateFlow()

    actual val unmetered: Boolean get() = mutableState.value.unmetered

    init {
        nw_path_monitor_set_update_handler(monitor) { path ->
            val online = path != null && nw_path_get_status(path) == nw_path_status_satisfied
            val unmetered = online && !nw_path_is_expensive(path)
            val localNetwork = online && (
                nw_path_uses_interface_type(path, nw_interface_type_wifi) ||
                    nw_path_uses_interface_type(path, nw_interface_type_wired)
                )
            val next = NetworkState(online = online, unmetered = unmetered, localNetwork = localNetwork)
            mutableState.value = next
            mutableOnline.value = next.online
        }
        nw_path_monitor_set_queue(monitor, dispatch_queue_create("app.tfdn.lirelle.network", null))
        nw_path_monitor_start(monitor)
    }
}
