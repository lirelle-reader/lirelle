package app.tfdn.lirelle.feature.player.di

import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.feature.player.controller.PlayerConnection
import app.tfdn.lirelle.feature.player.controller.SectionNames
import app.tfdn.lirelle.feature.player.controller.SessionSnapshot
import app.tfdn.lirelle.feature.player.service.PlayerCommand
import app.tfdn.lirelle.feature.player.tts.NoOpTtsPlaybackControls
import app.tfdn.lirelle.feature.player.tts.TtsPlaybackControls
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Placeholder connection on iOS until AVPlayer playback is wired in Part 2. */
private object NoOpPlayerConnection : PlayerConnection {
    override val snapshot: StateFlow<SessionSnapshot> = MutableStateFlow(SessionSnapshot())

    override fun send(command: PlayerCommand) = Unit

    override fun playPause() = Unit

    override fun setPlaying(playing: Boolean) = Unit

    override fun seekTo(chapterIndex: Int, positionMs: Long) = Unit

    override val connected: StateFlow<Boolean> = MutableStateFlow(false)

    override fun clear() = Unit
}

@BindingContainer
@ContributesTo(ProfileScope::class)
object PlayerIosControllerModule {

    @Provides
    @SingleIn(ProfileScope::class)
    fun playerConnection(): PlayerConnection = NoOpPlayerConnection

    @Provides
    fun ttsPlaybackControls(): TtsPlaybackControls = NoOpTtsPlaybackControls
}

@BindingContainer
@ContributesTo(AppScope::class)
object PlayerIosDeviceModule {

    @Provides
    fun sectionNames(): SectionNames = SectionNames { "Section $it" }
}
