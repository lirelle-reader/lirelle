package app.tfdn.lirelle.feature.reader.tts

import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.feature.player.tts.TtsSessionState
import app.tfdn.lirelle.feature.player.tts.TtsSource

/** EPUB reader UI state for TTS read-along. */
data class ReaderTtsUi(
    val available: Boolean = false,
    val session: TtsSessionState? = null,
    val following: Boolean = true,
    val sheetOpen: Boolean = false,
) {
    val active: Boolean get() = session != null
}

/** User actions for TTS inside the EPUB reader. */
interface ReaderTtsActions {
    fun startTtsHere() = Unit
    fun startTtsFromSelection() = Unit
    fun ttsPlayPause() = Unit
    fun ttsNextBlock() = Unit
    fun ttsPreviousBlock() = Unit
    fun ttsRetry() = Unit
    fun ttsStop() = Unit
    fun ttsBackToSpeech() = Unit
    fun openTtsSettings() = Unit
    fun closeTtsSettings() = Unit
    fun selectTtsVoice(voice: TtsVoice) = Unit
    fun setTtsSpeed(speed: Double) = Unit
    fun previewTtsVoice(voice: TtsVoice) = Unit
    fun switchTtsSource(source: TtsSource, persist: Boolean = true) = Unit
}
