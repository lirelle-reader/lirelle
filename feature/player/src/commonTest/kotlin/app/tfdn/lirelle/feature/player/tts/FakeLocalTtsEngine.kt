package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.library.model.LocalTtsProviderId
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.model.TtsVoiceQuality

/** In-memory [LocalTtsEngine] fake shared by common, Android, and iOS unit tests. */
class FakeLocalTtsEngine(
    var available: Boolean = true,
) : LocalTtsEngine {

    var voiceList: List<TtsVoice> = listOf(
        TtsVoice(
            id = "local-fr",
            name = "Thomas",
            shortName = "Thomas",
            language = "French",
            locale = "fr-FR",
            gender = "Male",
            providerId = LocalTtsProviderId,
            providerName = "Device",
            isLocal = true,
            quality = TtsVoiceQuality.Enhanced,
        ),
        TtsVoice(
            id = "local-en",
            name = "Samantha",
            shortName = "Samantha",
            language = "English",
            locale = "en-US",
            gender = "Female",
            providerId = LocalTtsProviderId,
            providerName = "Device",
            isLocal = true,
            quality = TtsVoiceQuality.Default,
        ),
    )

    var speakCalls = 0
    var lastSpokenText: String? = null
    var lastVoiceId: String? = null
    var lastSpeed: Double? = null
    var lastStartOffset: Int = 0
    var paused = false
    var stopped = false
    var released = false
    var resumeResult = true
    var deferPreviewDone = false
    val previewedVoices = mutableListOf<String>()

    var onWord: ((Int, Int) -> Unit)? = null
    var onCompleted: (() -> Unit)? = null
    var onError: (() -> Unit)? = null
    private var onExternalPause: (() -> Unit)? = null

    override suspend fun isAvailable(): Boolean = available

    override suspend fun voices(online: Boolean): List<TtsVoice> =
        if (online) voiceList else voiceList.filterNot { it.requiresNetwork }

    override fun speak(
        text: String,
        voiceId: String?,
        speed: Double,
        startOffset: Int,
        onWord: (charStart: Int, charEnd: Int) -> Unit,
        onCompleted: () -> Unit,
        onError: () -> Unit,
    ) {
        speakCalls++
        lastSpokenText = text
        lastVoiceId = voiceId
        lastSpeed = speed
        lastStartOffset = startOffset
        paused = false
        stopped = false
        this.onWord = onWord
        this.onCompleted = onCompleted
        this.onError = onError
    }

    override fun preview(voice: TtsVoice, sampleText: String, speed: Double, onDone: () -> Unit) {
        previewedVoices += voice.id
        if (!deferPreviewDone) onDone()
    }

    override fun setOnExternalPause(listener: (() -> Unit)?) {
        onExternalPause = listener
    }

    override fun pause() {
        paused = true
    }

    override fun resume(): Boolean {
        if (!resumeResult) return false
        paused = false
        return true
    }

    override fun stop() {
        stopped = true
        paused = false
        onWord = null
        onCompleted = null
        onError = null
    }

    override fun release() {
        released = true
        stop()
    }

    fun triggerExternalPause() {
        paused = true
        onExternalPause?.invoke()
    }
}
