package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.reader.settings.normalizeLanguageTag

/**
 * Picks the best on-device voice using:
 * 1. Saved voice for the book's OPF language
 * 2. First installed voice matching the book's language (lists are pre-sorted offline & quality first)
 * 3. Saved voice for the device language
 * 4. First installed voice matching the device language
 * 5. First installed voice on the device
 */
internal fun pickLocalVoice(
    voices: List<TtsVoice>,
    bookLanguage: String?,
    savedByLanguage: Map<String, String>,
    deviceLanguage: String,
): TtsVoice? {
    if (voices.isEmpty()) return null
    val normBook = normalizeLanguageTag(bookLanguage)
    val normDevice = normalizeLanguageTag(deviceLanguage)
    return normBook?.let { lang -> savedByLanguage[lang]?.let { id -> voices.firstOrNull { it.id == id } } }
        ?: normBook?.let { lang -> voices.firstOrNull { normalizeLanguageTag(it.locale) == lang } }
        ?: normDevice?.let { lang -> savedByLanguage[lang]?.let { id -> voices.firstOrNull { it.id == id } } }
        ?: normDevice?.let { lang -> voices.firstOrNull { normalizeLanguageTag(it.locale) == lang } }
        ?: voices.first()
}

/** Picks the saved server voice or falls back to the first voice matching [deviceLanguage]. */
internal fun pickServerVoice(voices: List<TtsVoice>, savedVoiceId: String?, deviceLanguage: String): TtsVoice {
    val normDevice = normalizeLanguageTag(deviceLanguage)
    return savedVoiceId?.let { id -> voices.firstOrNull { it.id == id } }
        ?: normDevice?.let { lang -> voices.firstOrNull { it.locale.lowercase().startsWith(lang) } }
        ?: voices.first()
}

/** Chooses initial TTS engine based on server availability, local availability, and user preference. */
internal fun chooseInitialSource(
    serverAvailable: Boolean,
    localAvailable: Boolean,
    preferLocal: Boolean,
): TtsSource = when {
    localAvailable && (!serverAvailable || preferLocal) -> TtsSource.Local
    serverAvailable -> TtsSource.Server
    localAvailable -> TtsSource.Local
    else -> TtsSource.Server
}
