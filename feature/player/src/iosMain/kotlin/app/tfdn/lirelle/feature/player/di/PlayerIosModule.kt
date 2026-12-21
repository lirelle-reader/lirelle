package app.tfdn.lirelle.feature.player.di

import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.feature.player.controller.IosPlayerConnection
import app.tfdn.lirelle.feature.player.controller.PlayerConnection
import app.tfdn.lirelle.feature.player.controller.PlayerController
import app.tfdn.lirelle.feature.player.controller.PlayerControllerScope
import app.tfdn.lirelle.feature.player.controller.SectionNames
import app.tfdn.lirelle.feature.player.tts.IosTtsAudioEngine
import app.tfdn.lirelle.feature.player.tts.IosTtsServiceHost
import app.tfdn.lirelle.feature.player.tts.TtsController
import app.tfdn.lirelle.feature.player.tts.TtsPlaybackControls
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@BindingContainer
@ContributesTo(ProfileScope::class)
object PlayerIosControllerModule {

    @Provides
    fun playerConnection(connection: IosPlayerConnection): PlayerConnection = connection

    @Provides
    @IntoSet
    fun playerCloser(connection: IosPlayerConnection): ProfileCloser = ProfileCloser { connection.release() }

    @Provides
    @SingleIn(ProfileScope::class)
    fun ttsController(
        repository: TtsRepository,
        playerController: PlayerController,
        @PlayerControllerScope scope: CoroutineScope,
    ): TtsController {
        val engine = IosTtsAudioEngine(scope)
        val serviceHost = IosTtsServiceHost(onSessionEnded = engine::deactivateSession)
        val tts = TtsController(
            repository = repository,
            engine = engine,
            serviceHost = serviceHost,
            scope = scope,
            stopOtherPlayback = {
                if (playerController.state.value.bookId != null) {
                    playerController.stopListening()
                }
            },
        )
        serviceHost.attachControls(tts)
        scope.launch {
            tts.state.map { it != null }.distinctUntilChanged().collectLatest { active ->
                if (active) {
                    playerController.state.collect { audio ->
                        if (audio.playing) tts.stop()
                    }
                }
            }
        }
        return tts
    }

    @Provides
    fun ttsPlaybackControls(controller: TtsController): TtsPlaybackControls = controller

    @Provides
    @IntoSet
    fun ttsCloser(controller: TtsController): ProfileCloser = ProfileCloser { controller.release() }
}

@BindingContainer
@ContributesTo(AppScope::class)
object PlayerIosDeviceModule {

    @Provides
    fun sectionNames(): SectionNames = SectionNames { "Section $it" }
}
