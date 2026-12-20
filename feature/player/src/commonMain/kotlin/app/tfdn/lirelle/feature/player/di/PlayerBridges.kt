package app.tfdn.lirelle.feature.player.di

import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.feature.player.controller.PlayerController
import app.tfdn.lirelle.feature.player.controller.PlayerControllerScope
import app.tfdn.lirelle.feature.player.tts.TtsPlaybackControls
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.CoroutineScope

/** The shared player objects of the open profile, bridged into [ViewModelScope]. */
@ContributesTo(ProfileScope::class)
interface SharedPlayerProfileEntry {
    fun playerController(): PlayerController

    fun ttsPlaybackControls(): TtsPlaybackControls

    @PlayerControllerScope
    fun playerControllerScope(): CoroutineScope
}

/**
 * Gives view models the player's shared objects of the open profile. Unscoped, so each view model gets those of
 * the profile open when it is made.
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object PlayerBridges {

    @Provides
    fun controller(current: CurrentProfile): PlayerController =
        current.entry<SharedPlayerProfileEntry>().playerController()

    @Provides
    fun ttsPlaybackControls(current: CurrentProfile): TtsPlaybackControls =
        current.entry<SharedPlayerProfileEntry>().ttsPlaybackControls()

    @Provides
    @PlayerControllerScope
    fun controllerScope(current: CurrentProfile): CoroutineScope =
        current.entry<SharedPlayerProfileEntry>().playerControllerScope()
}
