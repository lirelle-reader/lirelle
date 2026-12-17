package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.StoryEntity
import app.tfdn.lirelle.core.library.model.StoryEntityKind
import app.tfdn.lirelle.core.library.model.StoryGuide
import app.tfdn.lirelle.core.library.model.StoryJoin
import app.tfdn.lirelle.core.library.model.StoryName
import app.tfdn.lirelle.core.library.model.StorySection
import app.tfdn.lirelle.core.library.model.StorySpot
import app.tfdn.lirelle.core.library.model.StorySummary
import app.tfdn.lirelle.core.library.model.StoryTextEntry
import app.tfdn.lirelle.core.library.model.StoryThrough
import app.tfdn.lirelle.core.library.model.StoryTie
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryEntityDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryGuidePayloadDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryJoinDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StorySpotDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryThroughDto
import app.tfdn.lirelle.source.bookorbit.library.dto.StoryTieDto
import kotlin.time.Instant

internal object StoryGuideMapper {

    fun map(dto: StoryGuidePayloadDto): StoryGuide = StoryGuide(
        format = dto.format,
        builtAt = dto.builtAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        language = dto.language?.takeIf { it.isNotBlank() },
        sections = dto.sections.map { s ->
            StorySection(index = s.s, title = s.title?.takeIf { it.isNotBlank() }, chars = s.chars.coerceAtLeast(0))
        },
        entities = dto.entities.map(::mapEntity),
        ties = dto.ties.map(::mapTie),
        summaries = dto.summaries.map { s ->
            StorySummary(through = mapThrough(s.through), text = s.text)
        },
    )

    private fun mapThrough(dto: StoryThroughDto): StoryThrough {
        val isEnd = dto.end ?: (dto.o == null)
        val offset = if (isEnd) null else dto.o?.coerceAtLeast(0)
        return StoryThrough(section = dto.s, end = isEnd, offset = offset)
    }

    private fun mapSpot(dto: StorySpotDto) = StorySpot(
        section = dto.s,
        offset = dto.o.coerceAtLeast(0),
        quote = dto.q,
    )

    private fun mapJoin(dto: StoryJoinDto) = StoryJoin(
        key = dto.key,
        name = dto.name,
        names = dto.names.map { StoryName(it.text, mapSpot(it.at)) },
        lines = dto.lines.map { StoryTextEntry(mapThrough(it.through), it.text) },
        profiles = dto.profiles.map { StoryTextEntry(mapThrough(it.through), it.text) },
        revealAt = mapSpot(dto.at),
    )

    private fun mapEntity(dto: StoryEntityDto) = StoryEntity(
        key = dto.key,
        name = dto.name,
        kind = mapKind(dto.kind),
        names = dto.names.map { StoryName(it.text, mapSpot(it.at)) },
        joins = dto.joins.map(::mapJoin),
        lines = dto.lines.map { StoryTextEntry(mapThrough(it.through), it.text) },
        profiles = dto.profiles.map { StoryTextEntry(mapThrough(it.through), it.text) },
    )

    private fun mapTie(dto: StoryTieDto) = StoryTie(
        key = dto.key,
        aKey = dto.a,
        bKey = dto.b,
        type = dto.type,
        label = dto.label.ifBlank { dto.type.replace('_', ' ') },
        at = mapSpot(dto.at),
        quotes = dto.quotes.map(::mapSpot),
        count = dto.count.coerceAtLeast(dto.quotes.size),
    )

    private fun mapKind(raw: String): StoryEntityKind = when (raw.lowercase()) {
        "character" -> StoryEntityKind.Character
        "place" -> StoryEntityKind.Place
        "group" -> StoryEntityKind.Group
        "event" -> StoryEntityKind.Event
        "object" -> StoryEntityKind.Object
        "idea" -> StoryEntityKind.Idea
        else -> StoryEntityKind.Other
    }
}
