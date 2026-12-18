package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.StoryEntityKind
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryEntityDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryGuidePayloadDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryJoinDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryNameDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StorySectionDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StorySpotDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StorySummaryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryTextEntryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryThroughDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryTieDto
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import org.junit.Test

class StoryGuideMapperTest {

    @Test
    fun mapsPayloadAndFallsBackGracefullyOnUnknownKindAndBlankLabel() {
        val dto = StoryGuidePayloadDto(
            format = 1,
            builtAt = "2026-11-09T10:00:00.000Z",
            language = "en",
            sections = listOf(StorySectionDto(s = 3, title = "Chapter 1", chars = 112)),
            entities = listOf(
                StoryEntityDto(
                    key = "holmes",
                    name = "Sherlock Holmes",
                    kind = "character",
                    names = listOf(StoryNameDto("Sherlock Holmes", StorySpotDto(3, 10, "Sherlock Holmes"))),
                    joins = listOf(
                        StoryJoinDto(
                            key = "stranger",
                            name = "the stranger",
                            names = listOf(StoryNameDto("the stranger", StorySpotDto(3, 2, "the stranger"))),
                            lines = listOf(StoryTextEntryDto(StoryThroughDto(3, end = true), "A stranger")),
                            at = StorySpotDto(3, 10, "the stranger was Holmes"),
                        ),
                    ),
                    lines = listOf(StoryTextEntryDto(StoryThroughDto(3, end = true), "Consulting detective")),
                ),
                StoryEntityDto(
                    key = "mystery-kind",
                    name = "Artifact",
                    kind = "unrecognized_future_kind",
                    names = listOf(StoryNameDto("Artifact", StorySpotDto(3, 20, "Artifact"))),
                ),
            ),
            ties = listOf(
                StoryTieDto(
                    key = "holmes|works_with|watson",
                    a = "holmes",
                    b = "watson",
                    type = "works_with",
                    label = "",
                    at = StorySpotDto(3, 50, "Holmes works with Watson"),
                    quotes = listOf(StorySpotDto(3, 50, "Holmes works with Watson")),
                    count = 1,
                ),
            ),
            summaries = listOf(StorySummaryDto(StoryThroughDto(3, end = true), "Holmes meets Watson.")),
        )

        val mapped = StoryGuideMapper.map(dto)

        assertThat(mapped.builtAt).isEqualTo(Instant.parse("2026-11-09T10:00:00.000Z"))
        assertThat(mapped.sections).hasSize(1)
        assertThat(mapped.entities[0].kind).isEqualTo(StoryEntityKind.Character)
        assertThat(mapped.entities[0].joins).hasSize(1)
        assertThat(mapped.entities[1].kind).isEqualTo(StoryEntityKind.Other)
        assertThat(mapped.ties.single().label).isEqualTo("works with")
        assertThat(mapped.summaries.single().text).isEqualTo("Holmes meets Watson.")
    }

    @Test
    fun mapsMidChapterThroughAnchorWithOffset() {
        val dto = StoryGuidePayloadDto(
            summaries = listOf(
                StorySummaryDto(StoryThroughDto(s = 7, o = 12_000), "First half of chapter 7."),
                StorySummaryDto(StoryThroughDto(s = 7, end = true), "Second half of chapter 7."),
            ),
        )

        val mapped = StoryGuideMapper.map(dto)

        assertThat(mapped.summaries).hasSize(2)
        assertThat(mapped.summaries[0].through.section).isEqualTo(7)
        assertThat(mapped.summaries[0].through.end).isFalse()
        assertThat(mapped.summaries[0].through.offset).isEqualTo(12_000)
        assertThat(mapped.summaries[1].through.section).isEqualTo(7)
        assertThat(mapped.summaries[1].through.end).isTrue()
        assertThat(mapped.summaries[1].through.offset).isNull()
    }
}
