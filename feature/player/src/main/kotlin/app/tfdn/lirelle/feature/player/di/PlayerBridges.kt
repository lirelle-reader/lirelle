package app.tfdn.lirelle.feature.player.di

import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.feature.player.car.CarCoverFiles
import app.tfdn.lirelle.feature.player.controller.PlayerController
import app.tfdn.lirelle.feature.player.controller.PlayerControllerScope
import app.tfdn.lirelle.feature.player.service.LastBookMark
import app.tfdn.lirelle.feature.player.service.PlaybackParts
import app.tfdn.lirelle.feature.player.tts.TtsController
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.CoroutineScope

/** The player's objects of the open profile, bridged into [AppScope]. */
@ContributesTo(ProfileScope::class)
interface PlayerProfileEntry {
    fun playerController(): PlayerController

    fun ttsController(): TtsController

    @PlayerControllerScope
    fun playerControllerScope(): CoroutineScope

    /**
     * Everything the playback service is made of, in one piece: the service takes this entry once and builds
     * itself from it, so it is never made of the objects of two profiles, nor of a profile that closed.
     */
    fun playbackParts(): PlaybackParts

    /** For the play button's receiver, which is nobody's to inject. */
    fun lastBookMark(): LastBookMark

    /** For the provider of the car's covers, which the system makes. */
    fun carCovers(): CarCoverFiles
}

/**
 * The way to the open profile for the play button's receiver, which Media3 makes, and for the provider of the
 * car's covers, which the system makes.
 */
@ContributesTo(AppScope::class)
interface PlayerReceiverEntry {
    fun currentProfile(): CurrentProfile
}

/**
 * Gives view models the player's objects of the open profile. Unscoped, so each view model gets those of
 * the profile open when it is made.
 *
 * The playback service has no such bridge: a bridge gives a screen that is leaving the objects of the profile
 * closed last, and each one asks for the profile anew. The service plays, so it takes one open profile, once
 * ([PlayerProfileEntry.playbackParts]).
 */
@BindingContainer
@ContributesTo(ViewModelScope::class)
object PlayerBridges {

    @Provides
    fun controller(current: CurrentProfile): PlayerController = current.entry<PlayerProfileEntry>().playerController()

    @Provides
    fun ttsController(current: CurrentProfile): TtsController = current.entry<PlayerProfileEntry>().ttsController()

    @Provides
    @PlayerControllerScope
    fun controllerScope(current: CurrentProfile): CoroutineScope =
        current.entry<PlayerProfileEntry>().playerControllerScope()
}
