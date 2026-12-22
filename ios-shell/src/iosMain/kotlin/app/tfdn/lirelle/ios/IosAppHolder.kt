package app.tfdn.lirelle.ios

import app.tfdn.lirelle.ios.di.IosAppGraph
import dev.zacsweers.metro.createGraph
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-wide holder for the iOS Metro dependency graph, ViewModel factory, and profile lifecycle.
 */
internal object IosAppHolder {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val graph: IosAppGraph by lazy {
        createGraph<IosAppGraph>().also { appGraph ->
            appGraph.profileGraphs.open(appScope)
            appGraph.silentProfileRefresher.start(appScope)
        }
    }

    val viewModelFactory: MetroViewModelFactory by lazy {
        graph.viewModelSubgraphFactory.create().metroViewModelFactory
    }
}
