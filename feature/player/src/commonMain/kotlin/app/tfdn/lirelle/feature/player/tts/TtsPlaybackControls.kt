package app.tfdn.lirelle.feature.player.tts

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Minimal surface of a server-side TTS session needed by the shared mini-player. */
interface TtsPlaybackControls {
    val state: StateFlow<TtsSessionState?>

    fun playPause()

    fun previousBlock()

    fun stop()
}

/** No-op implementation for platforms without server-side TTS playback wired yet. */
object NoOpTtsPlaybackControls : TtsPlaybackControls {
    override val state: StateFlow<TtsSessionState?> = MutableStateFlow(null)

    override fun playPause() = Unit

    override fun previousBlock() = Unit

    override fun stop() = Unit
}
