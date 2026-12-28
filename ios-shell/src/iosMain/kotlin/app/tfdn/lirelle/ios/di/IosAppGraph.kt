package app.tfdn.lirelle.ios.di

import androidx.lifecycle.ViewModel
import app.tfdn.lirelle.core.downloads.engine.IosBackgroundDownloadSession
import app.tfdn.lirelle.core.network.AuthRepository
import app.tfdn.lirelle.core.network.OidcRedirectRelay
import app.tfdn.lirelle.core.network.SilentProfileRefresher
import app.tfdn.lirelle.core.network.di.AppVersion
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.DeviceSignals
import app.tfdn.lirelle.core.session.profile.OpenProfiles
import app.tfdn.lirelle.core.session.profile.ProfileGraphs
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.feature.settings.appearance.AppearanceStore
import app.tfdn.lirelle.feature.settings.appearance.NightMode
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provider
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import kotlin.reflect.KClass

/** Root Metro dependency graph for the iOS application. */
@DependencyGraph(AppScope::class)
interface IosAppGraph {
    val profileGraphs: ProfileGraphs
    val openProfiles: OpenProfiles
    val backgroundDownloads: IosBackgroundDownloadSession
    val signals: DeviceSignals
    val silentProfileRefresher: SilentProfileRefresher
    val oidcRedirects: OidcRedirectRelay
    val authRepository: AuthRepository
    val appearanceStore: AppearanceStore
    val nightMode: NightMode

    @AppVersion
    val appVersion: String
    val viewModelSubgraphFactory: IosViewModelSubgraph.Factory
}

/**
 * Sibling graph extension of [app.tfdn.lirelle.core.session.profile.ProfileComponent] hosting ViewModels and
 * their [app.tfdn.lirelle.core.session.profile.CurrentProfile] bridges so profile-scoped bindings never resolve
 * through a ViewModel bridge.
 */
@GraphExtension(ViewModelScope::class)
interface IosViewModelSubgraph : ViewModelGraph {

    @ContributesTo(AppScope::class)
    @GraphExtension.Factory
    interface Factory {
        fun create(): IosViewModelSubgraph
    }
}

@Inject
@SingleIn(ViewModelScope::class)
@ContributesBinding(ViewModelScope::class)
class IosViewModelFactory(
    override val viewModelProviders: Map<KClass<out ViewModel>, Provider<ViewModel>>,
    override val assistedFactoryProviders: Map<KClass<out ViewModel>, Provider<ViewModelAssistedFactory>>,
    override val manualAssistedFactoryProviders:
        Map<KClass<out ManualViewModelAssistedFactory>, Provider<ManualViewModelAssistedFactory>>,
) : MetroViewModelFactory()
