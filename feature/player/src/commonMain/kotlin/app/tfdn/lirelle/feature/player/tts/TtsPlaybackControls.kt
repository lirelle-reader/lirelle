package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.library.model.TtsVoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Shared surface of an active TTS session used by both the EPUB reader and the shell mini-player. */
interface TtsPlaybackControls {
    val state: StateFlow<TtsSessionState?>

    fun start(request: TtsStartRequest)

    fun playPause()

    fun nextBlock()

    fun previousBlock()

    fun retry()

    fun loadVoices()

    fun selectVoice(voice: TtsVoice)

    fun setSpeed(speed: Double)

    fun previewVoice(voice: TtsVoice)

    fun switchSource(source: TtsSource, persist: Boolean = true) = Unit

    suspend fun isLocalAvailable(): Boolean = false

    fun stop()
}

/** No-op implementation for platforms or tests without TTS playback wired. */
object NoOpTtsPlaybackControls : TtsPlaybackControls {
    override val state: StateFlow<TtsSessionState?> = MutableStateFlow(null)

    override fun start(request: TtsStartRequest) = Unit

    override fun playPause() = Unit

    override fun nextBlock() = Unit

    override fun previousBlock() = Unit

    override fun retry() = Unit

    override fun loadVoices() = Unit

    override fun selectVoice(voice: TtsVoice) = Unit

    override fun setSpeed(speed: Double) = Unit

    override fun previewVoice(voice: TtsVoice) = Unit

    override fun stop() = Unit
}
