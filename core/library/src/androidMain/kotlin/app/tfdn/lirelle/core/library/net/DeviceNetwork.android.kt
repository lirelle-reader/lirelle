package app.tfdn.lirelle.core.library.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import app.tfdn.lirelle.core.session.profile.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Inject
@SingleIn(AppScope::class)
actual class DeviceNetwork(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val mutableState =
        MutableStateFlow(stateOf(connectivity.getNetworkCapabilities(connectivity.activeNetwork)))
    private val mutableOnline = MutableStateFlow(mutableState.value.online)

    actual val state: StateFlow<NetworkState> = mutableState.asStateFlow()

    actual val online: StateFlow<Boolean> = mutableOnline.asStateFlow()

    actual val unmetered: Boolean get() = mutableState.value.unmetered

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
            tell(stateOf(capabilities))

        override fun onLost(network: Network) = tell(NetworkState(online = false, unmetered = false))
    }

    init {
        connectivity.registerDefaultNetworkCallback(callback)
    }

    private fun tell(state: NetworkState) {
        mutableState.value = state
        mutableOnline.value = state.online
    }

    private companion object {
        fun stateOf(capabilities: NetworkCapabilities?) = NetworkState(
            online = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            unmetered = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
            localNetwork = capabilities != null && (
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                ),
        )
    }
}
