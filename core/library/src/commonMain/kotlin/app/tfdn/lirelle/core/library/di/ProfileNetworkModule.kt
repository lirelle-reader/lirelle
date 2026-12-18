package app.tfdn.lirelle.core.library.di

import app.tfdn.lirelle.core.library.net.DeviceNetwork
import app.tfdn.lirelle.core.library.net.ProfileNetwork
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.DeviceSignals
import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.core.session.profile.entry
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope

/**
 * The network of one profile: the only place where a profile's objects meet the device's network, so that
 * none of them goes on asking a server that no longer takes the profile's session.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object ProfileNetworkModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun profileNetwork(
        device: DeviceNetwork,
        signals: DeviceSignals,
        session: ProfileSession,
        @ProfileLife life: CoroutineScope,
    ): ProfileNetwork = ProfileNetwork(device.state, signals.networkAvailable, session.signInNeeded, life)
}

/** The open profile's network, for what Metro cannot inject it into directly. */
@ContributesTo(ProfileScope::class)
interface NetworkProfileEntry {
    fun profileNetwork(): ProfileNetwork
}

/**
 * Gives view models the network of the open profile. Unscoped, and in no component that outlives a profile:
 * each view model gets that of the profile open when it is made.
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object ProfileNetworkBridge {

    @Provides
    fun network(current: CurrentProfile): ProfileNetwork = current.entry<NetworkProfileEntry>().profileNetwork()
}
