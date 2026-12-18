package app.tfdn.lirelle.source.bookorbit.library.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class TtsProviderDto(
    val id: String,
    val name: String,
    val type: String? = null,
)

@Serializable
internal data class TtsVoiceDto(
    val id: String,
    val name: String,
    val shortName: String = name,
    val language: String = "",
    val locale: String = "",
    val gender: String = "",
    val providerId: String,
    val providerName: String = "",
)

@Serializable
internal data class TtsPreferencesDto(
    val providerId: String? = null,
    val voiceId: String? = null,
    val speed: Double = 1.0,
    val isBookOverride: Boolean = false,
)

@Serializable
internal data class UpdateTtsPreferencesRequest(
    val providerId: String,
    val voiceId: String,
    val speed: Double,
)

@Serializable
internal data class TtsChapterSentenceDto(
    val index: Int,
    val text: String,
)

@Serializable
internal data class TtsChapterTextDto(
    val chapterIndex: Int,
    val sentences: List<TtsChapterSentenceDto> = emptyList(),
)

@Serializable
internal data class SynthesizeTtsRequest(
    val text: String,
    val voiceId: String,
    val providerId: String,
    val speed: Double,
    val format: String = "mp3",
)

@Serializable
internal data class PreviewVoiceRequest(
    val providerId: String,
    val voiceId: String,
)

@Serializable
internal data class TtsWordTimingDto(
    val word: String,
    val startTime: Double,
    val endTime: Double,
)

@Serializable
internal data class TtsCaptionedSpeechDto(
    val audio: String,
    val format: String = "mp3",
    val words: List<TtsWordTimingDto> = emptyList(),
)
