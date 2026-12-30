package app.tfdn.lirelle.feature.player.di

import app.tfdn.lirelle.core.audio.playback.IosAudioSession
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.net.DeviceNetwork
import app.tfdn.lirelle.core.reader.cache.ReaderCache
import app.tfdn.lirelle.core.reader.settings.ReaderSettingsStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ProfileCloser
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.feature.player.controller.IosPlayerConnection
import app.tfdn.lirelle.feature.player.controller.PlayerConnection
import app.tfdn.lirelle.feature.player.controller.PlayerController
import app.tfdn.lirelle.feature.player.controller.PlayerControllerScope
import app.tfdn.lirelle.feature.player.controller.SectionNames
import app.tfdn.lirelle.feature.player.tts.IosLocalTtsEngine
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
    @Suppress("LongParameterList") // Metro provider wiring profile-scoped dependencies for dual-engine TTS.
    fun ttsController(
        repository: TtsRepository,
        playerConnection: IosPlayerConnection,
        playerController: PlayerController,
        settingsStore: ReaderSettingsStore,
        readerCache: ReaderCache,
        deviceNetwork: DeviceNetwork,
        @PlayerControllerScope scope: CoroutineScope,
    ): TtsController {
        val audioSession = IosAudioSession()
        val engine = IosTtsAudioEngine(scope, audioSession = audioSession)
        val localEngine = IosLocalTtsEngine(audioSession = audioSession)
        val serviceHost = IosTtsServiceHost(
            scope = scope,
            fetchArtwork = playerConnection::fetchArtwork,
            onSessionEnded = {
                engine.deactivateSession()
                localEngine.deactivateSession()
            },
        )
        val tts = TtsController(
            repository = repository,
            engine = engine,
            serviceHost = serviceHost,
            scope = scope,
            stopOtherPlayback = {
                if (playerConnection.snapshot.value.bookId != null) {
                    playerController.stopListening()
                }
            },
            localEngine = localEngine,
            settingsStore = settingsStore,
            readerCache = readerCache,
            isOnline = { deviceNetwork.state.value.online },
        )
        serviceHost.attachControls(tts)
        playerConnection.onBeforePlaybackStart = {
            if (tts.state.value != null) {
                tts.stop()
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
