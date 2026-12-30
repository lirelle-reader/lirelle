package app.tfdn.lirelle.core.library.model

/** Provider identifier reserved for native on-device TTS engines (Android TextToSpeech / iOS AVSpeechSynthesizer). */
const val LocalTtsProviderId = "local"

/** Quality tier reported by a TTS voice (used for sorting and optional UI badges). */
enum class TtsVoiceQuality {
    Default,
    Enhanced,
    Premium,
}

/** A TTS provider configured on the server (e.g. Kokoro via OpenAI-compatible API). */
data class TtsProvider(
    val id: String,
    val name: String,
)

/** A voice offered by a server-side or on-device TTS provider. */
data class TtsVoice(
    val id: String,
    val name: String,
    val shortName: String,
    val language: String,
    val locale: String,
    val gender: String,
    val providerId: String,
    val providerName: String,
    val isLocal: Boolean = false,
    val requiresNetwork: Boolean = false,
    val quality: TtsVoiceQuality = TtsVoiceQuality.Default,
)

/** Effective TTS voice and speed preferences for a book. */
data class TtsPreferences(
    val providerId: String? = null,
    val voiceId: String? = null,
    val speed: Double = DefaultSpeed,
    val isBookOverride: Boolean = false,
) {
    companion object {
        const val DefaultSpeed = 1.0
    }
}

/** One spoken text block extracted from an EPUB spine section (aligned 1:1 with Foliate DOM blocks). */
data class TtsChapterBlock(
    val index: Int,
    val text: String,
)

/** All spoken text blocks of one EPUB spine section. */
data class TtsChapterText(
    val chapterIndex: Int,
    val blocks: List<TtsChapterBlock>,
)

/** Timing of a single spoken word inside a synthesized audio clip, in seconds. */
data class TtsWordTiming(
    val word: String,
    val startTimeSec: Double,
    val endTimeSec: Double,
)

/** Synthesized audio clip with optional word-level timings for synchronized highlighting. */
@Suppress("ArrayInDataClass") // ByteArray compared by reference is fine; equality is not used on audio clips.
data class TtsCaptionedAudio(
    val audioBytes: ByteArray,
    val format: String,
    val words: List<TtsWordTiming>,
)
