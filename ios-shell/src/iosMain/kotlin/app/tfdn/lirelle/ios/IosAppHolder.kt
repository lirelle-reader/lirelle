package app.tfdn.lirelle.ios

import app.tfdn.lirelle.core.ui.newIosSingletonImageLoader
import app.tfdn.lirelle.ios.di.IosAppGraph
import app.tfdn.lirelle.ios.di.IosWatchProfileEntry
import coil3.SingletonImageLoader
import dev.zacsweers.metro.createGraph
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Process-wide holder for the iOS Metro dependency graph, ViewModel factory, and profile lifecycle.
 */
internal object IosAppHolder {
    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val mutablePendingOpenDownloads = MutableStateFlow<String?>(null)
    internal val pendingOpenDownloads: StateFlow<String?> = mutablePendingOpenDownloads.asStateFlow()

    val graph: IosAppGraph by lazy {
        SingletonImageLoader.setSafe { context -> newIosSingletonImageLoader(context) }
        createGraph<IosAppGraph>().also { appGraph ->
            appGraph.profileGraphs.open(appScope)
            appGraph.silentProfileRefresher.start(appScope)
            appScope.launch {
                appGraph.openProfiles.current.collect { open ->
                    (open?.component as? IosWatchProfileEntry)?.watchBridge()
                }
            }
        }
    }

    val viewModelFactory: MetroViewModelFactory by lazy {
        graph.viewModelSubgraphFactory.create().metroViewModelFactory
    }

    internal fun requestOpenDownloads(profileId: String) {
        mutablePendingOpenDownloads.value = profileId
    }

    internal fun consumeOpenDownloads(expectedProfileId: String) {
        if (mutablePendingOpenDownloads.value == expectedProfileId) {
            mutablePendingOpenDownloads.value = null
        }
    }
}
