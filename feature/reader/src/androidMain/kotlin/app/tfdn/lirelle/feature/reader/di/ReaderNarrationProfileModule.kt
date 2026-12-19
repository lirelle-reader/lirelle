package app.tfdn.lirelle.feature.reader.di

import app.tfdn.lirelle.core.audio.narration.NarrationCursor
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.session.profile.entry
import app.tfdn.lirelle.feature.player.controller.PlayerController
import app.tfdn.lirelle.feature.player.narration.narrationActions
import app.tfdn.lirelle.feature.player.service.PlaybackServiceRunning
import app.tfdn.lirelle.feature.reader.narration.ControllerNarrationPlayer
import app.tfdn.lirelle.feature.reader.narration.ReaderNarrationPlayer
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides

/** Android-only player narration bindings for the open profile. */
@BindingContainer
@ContributesTo(ProfileScope::class)
object ReaderNarrationProfileModule {

    /** The narration of a read-along book is the profile's one player's. */
    @Provides
    fun narrationPlayer(controller: PlayerController, cursor: NarrationCursor): ReaderNarrationPlayer =
        ControllerNarrationPlayer(controller, cursor, PlaybackServiceRunning.running, controller.narrationActions())
}

@ContributesTo(ProfileScope::class)
interface ReaderNarrationProfileEntry {
    fun readerNarrationPlayer(): ReaderNarrationPlayer
}

@BindingContainer
@ContributesTo(ViewModelScope::class)
object ReaderNarrationBridges {

    @Provides
    fun narrationPlayer(current: CurrentProfile): ReaderNarrationPlayer =
        current.entry<ReaderNarrationProfileEntry>().readerNarrationPlayer()
}
