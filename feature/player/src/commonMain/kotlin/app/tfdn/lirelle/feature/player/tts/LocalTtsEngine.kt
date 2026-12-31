package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.library.model.TtsVoice

/**
 * Platform-native on-device speech synthesizer (`TextToSpeech` on Android, `AVSpeechSynthesizer` on iOS).
 * Reports character-offset word boundaries so the reader WebView highlights words in real time.
 */
@Suppress("TooManyFunctions") // Mirrors TtsAudioEngine lifecycle plus voice discovery and offset-based speech.
interface LocalTtsEngine {
    suspend fun isAvailable(): Boolean

    suspend fun voices(online: Boolean): List<TtsVoice>

    @Suppress("LongParameterList")
    fun speak(
        text: String,
        voiceId: String?,
        speed: Double,
        startOffset: Int = 0,
        onWord: (charStart: Int, charEnd: Int) -> Unit,
        onCompleted: () -> Unit,
        onError: () -> Unit,
    )

    fun preview(voice: TtsVoice, sampleText: String, speed: Double, onDone: () -> Unit)

    fun stopPreview() = Unit

    fun setOnExternalPause(listener: (() -> Unit)?) = Unit

    fun pause()

    fun resume(): Boolean

    fun stop()

    fun release()
}

/** No-op implementation for tests or platforms without a wired local synthesizer. */
object NoOpLocalTtsEngine : LocalTtsEngine {
    override suspend fun isAvailable(): Boolean = false

    override suspend fun voices(online: Boolean): List<TtsVoice> = emptyList()

    override fun speak(
        text: String,
        voiceId: String?,
        speed: Double,
        startOffset: Int,
        onWord: (charStart: Int, charEnd: Int) -> Unit,
        onCompleted: () -> Unit,
        onError: () -> Unit,
    ) = onError()

    override fun preview(voice: TtsVoice, sampleText: String, speed: Double, onDone: () -> Unit) = onDone()

    override fun pause() = Unit

    override fun resume(): Boolean = false

    override fun stop() = Unit

    override fun release() = Unit
}
