@file:JvmName("PlayerControllerModuleAndroidKt")

package app.tfdn.lirelle.feature.player.di

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.net.DeviceNetwork
import app.tfdn.lirelle.core.reader.cache.ReaderCache
import app.tfdn.lirelle.core.reader.settings.ReaderSettingsStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.feature.player.controller.MediaControllerConnection
import app.tfdn.lirelle.feature.player.controller.MediaSessionConnector
import app.tfdn.lirelle.feature.player.controller.PlayerConnection
import app.tfdn.lirelle.feature.player.controller.PlayerController
import app.tfdn.lirelle.feature.player.controller.PlayerControllerScope
import app.tfdn.lirelle.feature.player.controller.SectionNames
import app.tfdn.lirelle.feature.player.service.NarrationTexts
import app.tfdn.lirelle.feature.player.service.PlaybackServiceRunning
import app.tfdn.lirelle.feature.player.tts.AndroidLocalTtsEngine
import app.tfdn.lirelle.feature.player.tts.AndroidTtsServiceHost
import app.tfdn.lirelle.feature.player.tts.ExoTtsAudioEngine
import app.tfdn.lirelle.feature.player.tts.TtsController
import app.tfdn.lirelle.feature.player.tts.TtsPlaybackControls
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Android-side player bindings for one profile: MediaController connection and ExoPlayer-backed TTS.
 */
@BindingContainer
@ContributesTo(ProfileScope::class)
object PlayerAndroidControllerModule {

    /** One connection to the playback service for the profile's screens. */
    @Provides
    @SingleIn(ProfileScope::class)
    fun playerConnection(
        context: Context,
        @PlayerControllerScope scope: CoroutineScope,
    ): PlayerConnection =
        MediaControllerConnection(
            MediaSessionConnector(context),
            scope,
            ContextCompat.getMainExecutor(context),
            PlaybackServiceRunning.running,
        )

    @Provides
    @SingleIn(ProfileScope::class)
    @Suppress("LongParameterList") // Metro provider wiring profile-scoped dependencies for dual-engine TTS.
    fun ttsController(
        context: Context,
        repository: TtsRepository,
        playerController: PlayerController,
        settingsStore: ReaderSettingsStore,
        readerCache: ReaderCache,
        deviceNetwork: DeviceNetwork,
        @PlayerControllerScope scope: CoroutineScope,
    ): TtsController {
        val engine = ExoTtsAudioEngine(context)
        val localEngine = AndroidLocalTtsEngine(context)
        val serviceHost = AndroidTtsServiceHost(context)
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
            localEngine = localEngine,
            settingsStore = settingsStore,
            readerCache = readerCache,
            isOnline = { deviceNetwork.state.value.online },
        )
        scope.launch {
            tts.state.map { it != null }.distinctUntilChanged().collectLatest { active ->
                if (active) {
                    playerController.state.collect { audio ->
                        if (audio.playing) tts.stop()
                    }
                }
            }
        }
        val mainLooper = Looper.getMainLooper()
        scope.coroutineContext[Job]?.invokeOnCompletion {
            if (mainLooper != null) {
                Handler(mainLooper).post {
                    engine.release()
                    localEngine.release()
                }
            } else {
                engine.release()
                localEngine.release()
            }
            serviceHost.update(null)
        }
        return tts
    }

    @Provides
    fun ttsPlaybackControls(ttsController: TtsController): TtsPlaybackControls = ttsController
}

/** What the player takes from the device, whoever is signed in. */
@BindingContainer
@ContributesTo(AppScope::class)
object PlayerDeviceModule {

    /** A narrated section without a title is named as the notification names it, in the device's language. */
    @Provides
    fun sectionNames(context: Context): SectionNames =
        SectionNames { NarrationTexts(context.resources).section(it) }
}
