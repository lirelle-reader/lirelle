package app.tfdn.lirelle.di

import android.content.Context
import androidx.lifecycle.ViewModel
import app.tfdn.lirelle.AppThemeAtStart
import app.tfdn.lirelle.core.network.OidcRedirectRelay
import app.tfdn.lirelle.core.network.SilentProfileRefresher
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.DeviceSignals
import app.tfdn.lirelle.core.session.profile.OpenProfiles
import app.tfdn.lirelle.core.session.profile.ProfileGraphs
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.profile.ProfileMigration
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provider
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import kotlin.reflect.KClass

@DependencyGraph(AppScope::class)
interface AppGraph {
    val migration: ProfileMigration
    val profileGraphs: ProfileGraphs
    val appThemeAtStart: AppThemeAtStart
    val signals: DeviceSignals
    val silentProfileRefresher: SilentProfileRefresher
    val oidcRedirects: OidcRedirectRelay
    val openProfiles: OpenProfiles
    val viewModelSubgraphFactory: ViewModelSubgraph.Factory

    @DependencyGraph.Factory
    interface Factory {
        fun create(@Provides context: Context): AppGraph
    }
}

/**
 * Sibling graph extension of [app.tfdn.lirelle.core.session.profile.ProfileComponent] hosting ViewModels and
 * their [app.tfdn.lirelle.core.session.profile.CurrentProfile] bridges so profile-scoped bindings never resolve
 * through a ViewModel bridge.
 */
@GraphExtension(ViewModelScope::class)
interface ViewModelSubgraph : ViewModelGraph {

    @ContributesTo(AppScope::class)
    @GraphExtension.Factory
    interface Factory {
        fun create(): ViewModelSubgraph
    }
}

@Inject
@SingleIn(ViewModelScope::class)
@ContributesBinding(ViewModelScope::class)
class LirelleViewModelFactory(
    override val viewModelProviders: Map<KClass<out ViewModel>, Provider<ViewModel>>,
    override val assistedFactoryProviders: Map<KClass<out ViewModel>, Provider<ViewModelAssistedFactory>>,
    override val manualAssistedFactoryProviders:
        Map<KClass<out ManualViewModelAssistedFactory>, Provider<ManualViewModelAssistedFactory>>,
) : MetroViewModelFactory()
