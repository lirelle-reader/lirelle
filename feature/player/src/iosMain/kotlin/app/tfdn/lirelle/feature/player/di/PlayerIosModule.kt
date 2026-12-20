package app.tfdn.lirelle.feature.player.di

import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.feature.player.controller.IosPlayerConnection
import app.tfdn.lirelle.feature.player.controller.PlayerConnection
import app.tfdn.lirelle.feature.player.controller.SectionNames
import app.tfdn.lirelle.feature.player.tts.NoOpTtsPlaybackControls
import app.tfdn.lirelle.feature.player.tts.TtsPlaybackControls
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides

@BindingContainer
@ContributesTo(ProfileScope::class)
object PlayerIosControllerModule {

    @Provides
    fun playerConnection(connection: IosPlayerConnection): PlayerConnection = connection

    @Provides
    @IntoSet
    fun playerCloser(connection: IosPlayerConnection): ProfileCloser = ProfileCloser { connection.release() }

    @Provides
    fun ttsPlaybackControls(): TtsPlaybackControls = NoOpTtsPlaybackControls
}

@BindingContainer
@ContributesTo(AppScope::class)
object PlayerIosDeviceModule {

    @Provides
    fun sectionNames(): SectionNames = SectionNames { "Section $it" }
}
