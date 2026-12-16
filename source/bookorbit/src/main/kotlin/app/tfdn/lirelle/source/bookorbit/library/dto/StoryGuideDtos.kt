package app.tfdn.lirelle.source.bookorbit.library.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class StoryGuidePayloadDto(
    val format: Int = 1,
    val builtAt: String? = null,
    val language: String? = null,
    val sections: List<StorySectionDto> = emptyList(),
    val entities: List<StoryEntityDto> = emptyList(),
    val ties: List<StoryTieDto> = emptyList(),
    val summaries: List<StorySummaryDto> = emptyList(),
)

@Serializable
internal data class StorySectionDto(
    val s: Int,
    val title: String? = null,
    val chars: Int = 0,
)

@Serializable
internal data class StorySpotDto(
    val s: Int,
    val o: Int = 0,
    val q: String = "",
)

@Serializable
internal data class StoryThroughDto(
    val s: Int,
    val o: Int? = null,
    val end: Boolean? = null,
)

@Serializable
internal data class StoryNameDto(
    val text: String,
    val at: StorySpotDto,
)

@Serializable
internal data class StoryTextEntryDto(
    val through: StoryThroughDto,
    val text: String,
)

@Serializable
internal data class StoryJoinDto(
    val key: String,
    val name: String,
    val names: List<StoryNameDto> = emptyList(),
    val lines: List<StoryTextEntryDto> = emptyList(),
    val profiles: List<StoryTextEntryDto> = emptyList(),
    val at: StorySpotDto,
)

@Serializable
internal data class StoryEntityDto(
    val key: String,
    val name: String,
    val kind: String = "other",
    val names: List<StoryNameDto> = emptyList(),
    val joins: List<StoryJoinDto> = emptyList(),
    val lines: List<StoryTextEntryDto> = emptyList(),
    val profiles: List<StoryTextEntryDto> = emptyList(),
)

@Serializable
internal data class StoryTieDto(
    val key: String,
    val a: String,
    val b: String,
    val type: String = "",
    val label: String = "",
    val at: StorySpotDto,
    val quotes: List<StorySpotDto> = emptyList(),
    val count: Int = 0,
)

@Serializable
internal data class StorySummaryDto(
    val through: StoryThroughDto,
    val text: String,
)
