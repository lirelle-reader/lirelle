package app.tfdn.lirelle.core.library.model

private const val FinishedThresholdPercent = 100.0
private const val PercentScale = 100.0
private const val FirstSpineStep = 2
private val CfiSpineRegex = Regex("""epubcfi\(/6/(\d+)""")

/**
 * Reader position used to strictly bound a [StoryGuide] so nothing ahead of the reader is revealed.
 *
 * - [NotStarted]: reader has not opened or progressed into the book yet.
 * - [Position]: reader is at spine [section] and UTF-16 [offset] within that section.
 * - [EndOfBook]: book is finished; the entire guide is unlocked.
 */
sealed interface StoryGuideCutoff {
    data object NotStarted : StoryGuideCutoff
    data class Position(val section: Int, val offset: Int) : StoryGuideCutoff
    data object EndOfBook : StoryGuideCutoff
}

/** A spoiler-free entity view computed for a specific [StoryGuideCutoff]. */
data class ScopedStoryEntity(
    val key: String,
    val name: String,
    val kind: StoryEntityKind,
    val aliases: List<String>,
    val line: String?,
    val profile: String?,
    val firstSpot: StorySpot,
    val ties: List<ScopedStoryTie>,
)

/** One relationship of a [ScopedStoryEntity], pointing to [otherKey] / [otherName]. */
data class ScopedStoryTie(
    val key: String,
    val label: String,
    val otherKey: String,
    val otherName: String,
    val otherKind: StoryEntityKind,
    val outgoing: Boolean,
    val quotes: List<StorySpot>,
)

/** A chapter summary unlocked for the current [StoryGuideCutoff]. */
data class ScopedStorySummary(
    val sectionIndex: Int,
    val sectionTitle: String?,
    val text: String,
)

/** Result of applying [StoryGuideFilter.scope] to a [StoryGuide]. */
data class ScopedStoryGuide(
    val cutoff: StoryGuideCutoff,
    val currentSectionTitle: String?,
    val summaries: List<ScopedStorySummary>,
    val entities: List<ScopedStoryEntity>,
)

/** Pure spoiler-free filtering engine for [StoryGuide] payloads. */
@Suppress("TooManyFunctions") // Pure spoiler-free filtering engine and its cohesive internal helpers.
object StoryGuideFilter {

    /**
     * Computes a [StoryGuideCutoff] from live EPUB reader state.
     * When [sectionFraction] is null, uses offset `0` conservatively so unread text in the current section
     * is never spoiled.
     */
    fun cutoffFromReader(
        guide: StoryGuide,
        sectionIndex: Int,
        sectionFraction: Double?,
        atEnd: Boolean,
    ): StoryGuideCutoff {
        if (atEnd) return StoryGuideCutoff.EndOfBook
        val sectionChars = guide.sections.firstOrNull { it.index == sectionIndex }?.chars ?: 0
        val offset = if (sectionFraction != null && sectionChars > 0) {
            (sectionChars * sectionFraction.coerceIn(0.0, 1.0)).toInt()
        } else {
            0
        }
        return StoryGuideCutoff.Position(section = sectionIndex, offset = offset)
    }

    /**
     * Computes a [StoryGuideCutoff] from Book-page reading status, percentage, and optional EPUB CFI.
     */
    fun cutoffFromBookProgress(
        guide: StoryGuide,
        finished: Boolean,
        percentage: Double?,
        cfi: String?,
    ): StoryGuideCutoff {
        val cfiSection = extractSpineSection(cfi)
        return when {
            finished || (percentage != null && percentage >= FinishedThresholdPercent) -> StoryGuideCutoff.EndOfBook
            cfiSection != null -> StoryGuideCutoff.Position(section = cfiSection, offset = 0)
            percentage == null || percentage <= 0.0 -> StoryGuideCutoff.NotStarted
            else -> cutoffFromPercentage(guide.sections, percentage)
        }
    }

    /** Extracts the 0-based spine index from an EPUB CFI (`/6/{2*(s+1)}...`), or null when absent. */
    fun extractSpineSection(cfi: String?): Int? {
        if (cfi.isNullOrBlank()) return null
        val step = CfiSpineRegex.find(cfi)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
        if (step < FirstSpineStep || step % 2 != 0) return null
        return (step / 2) - 1
    }

    /** Filters [guide] strictly to [cutoff], keeping unrevealed [StoryJoin] identities separate. */
    fun scope(guide: StoryGuide, cutoff: StoryGuideCutoff): ScopedStoryGuide {
        val sectionTitles = guide.sections.associate { it.index to it.title }
        val currentTitle = when (cutoff) {
            StoryGuideCutoff.NotStarted -> null
            StoryGuideCutoff.EndOfBook -> guide.sections.lastOrNull()?.title
            is StoryGuideCutoff.Position -> sectionTitles[cutoff.section]
        }
        if (cutoff == StoryGuideCutoff.NotStarted) {
            return ScopedStoryGuide(
                cutoff = cutoff,
                currentSectionTitle = null,
                summaries = emptyList(),
                entities = emptyList(),
            )
        }

        val summaries = resolveSummaries(guide.summaries, cutoff, sectionTitles)

        val (rawEntities, keyRemap) = resolveEntities(guide.entities, cutoff)
        val byKey = rawEntities.associateBy { it.key }
        val tiesByEntity = resolveTies(guide.ties, cutoff, byKey, keyRemap)

        val entities = rawEntities
            .map { raw ->
                ScopedStoryEntity(
                    key = raw.key,
                    name = raw.name,
                    kind = raw.kind,
                    aliases = raw.aliases,
                    line = raw.line,
                    profile = raw.profile,
                    firstSpot = raw.firstSpot,
                    ties = tiesByEntity[raw.key].orEmpty(),
                )
            }
            .sortedWith(
                compareBy<ScopedStoryEntity>(
                    { it.kind.ordinal },
                    { it.firstSpot.section },
                    { it.firstSpot.offset },
                    { it.name.lowercase() },
                ),
            )

        return ScopedStoryGuide(
            cutoff = cutoff,
            currentSectionTitle = currentTitle,
            summaries = summaries,
            entities = entities,
        )
    }

    private fun resolveSummaries(
        summaries: List<StorySummary>,
        cutoff: StoryGuideCutoff,
        sectionTitles: Map<Int, String?>,
    ): List<ScopedStorySummary> = summaries
        .filter { it.through.isPassed(cutoff) }
        .sortedWith(
            compareBy(
                { it.through.section },
                { it.through.end },
                { it.through.offset ?: Int.MAX_VALUE },
            ),
        )
        .map { summary ->
            ScopedStorySummary(
                sectionIndex = summary.through.section,
                sectionTitle = sectionTitles[summary.through.section],
                text = summary.text,
            )
        }

    private fun cutoffFromPercentage(sections: List<StorySection>, percentage: Double): StoryGuideCutoff {
        val ordered = sections.sortedBy { it.index }
        val totalChars = ordered.sumOf { it.chars.coerceAtLeast(0).toLong() }
        if (totalChars <= 0L) return StoryGuideCutoff.NotStarted
        val target = (totalChars * (percentage.coerceIn(0.0, PercentScale) / PercentScale)).toLong()
        var acc = 0L
        for (sec in ordered) {
            val len = sec.chars.coerceAtLeast(0).toLong()
            if (target <= acc + len) {
                return StoryGuideCutoff.Position(section = sec.index, offset = (target - acc).toInt())
            }
            acc += len
        }
        val last = ordered.last()
        return StoryGuideCutoff.Position(section = last.index, offset = last.chars.coerceAtLeast(0))
    }

    private data class RawScopedEntity(
        val key: String,
        val name: String,
        val kind: StoryEntityKind,
        val aliases: List<String>,
        val line: String?,
        val profile: String?,
        val firstSpot: StorySpot,
    )

    private fun resolveEntities(
        entities: List<StoryEntity>,
        cutoff: StoryGuideCutoff,
    ): Pair<List<RawScopedEntity>, Map<String, String>> {
        val result = mutableListOf<RawScopedEntity>()
        val keyRemap = mutableMapOf<String, String>()

        for (entity in entities) {
            val revealedJoins = partitionJoins(entity, cutoff, result, keyRemap)
            buildParentEntity(entity, revealedJoins, cutoff)?.let { result += it }
        }
        return result.distinctBy { it.key } to keyRemap
    }

    private fun partitionJoins(
        entity: StoryEntity,
        cutoff: StoryGuideCutoff,
        standaloneOut: MutableList<RawScopedEntity>,
        keyRemap: MutableMap<String, String>,
    ): List<StoryJoin> {
        val revealed = mutableListOf<StoryJoin>()
        for (join in entity.joins) {
            if (join.revealAt.isBeforeOrAt(cutoff)) {
                revealed += join
                keyRemap[join.key] = entity.key
            } else {
                buildStandaloneJoin(join, entity.kind, cutoff)?.let { standaloneOut += it }
            }
        }
        return revealed
    }

    private fun buildParentEntity(
        entity: StoryEntity,
        revealedJoins: List<StoryJoin>,
        cutoff: StoryGuideCutoff,
    ): RawScopedEntity? {
        val visibleNames = buildList {
            addAll(entity.names.filter { it.at.isBeforeOrAt(cutoff) })
            revealedJoins.forEach { join -> addAll(join.names.filter { it.at.isBeforeOrAt(cutoff) }) }
        }.sortedWith(compareBy({ it.at.section }, { it.at.offset }))
        if (visibleNames.isEmpty()) return null

        val primaryName = entity.name.takeIf { name ->
            visibleNames.any { it.text.equals(name, ignoreCase = true) }
        } ?: visibleNames.first().text
        val aliases = visibleNames
            .map { it.text }
            .distinctBy { it.lowercase() }
            .filterNot { it.equals(primaryName, ignoreCase = true) }

        val line = entity.lines.lastOrNull { it.through.isPassed(cutoff) }?.text
            ?: revealedJoins.firstNotNullOfOrNull { j -> j.lines.lastOrNull { it.through.isPassed(cutoff) }?.text }
        val profile = entity.profiles.lastOrNull { it.through.isPassed(cutoff) }?.text
            ?: revealedJoins.firstNotNullOfOrNull { j ->
                j.profiles.lastOrNull { it.through.isPassed(cutoff) }?.text
            }

        return RawScopedEntity(
            key = entity.key,
            name = primaryName,
            kind = entity.kind,
            aliases = aliases,
            line = line,
            profile = profile,
            firstSpot = visibleNames.first().at,
        )
    }

    private fun buildStandaloneJoin(
        join: StoryJoin,
        kind: StoryEntityKind,
        cutoff: StoryGuideCutoff,
    ): RawScopedEntity? {
        val visibleNames = join.names
            .filter { it.at.isBeforeOrAt(cutoff) }
            .sortedWith(compareBy({ it.at.section }, { it.at.offset }))
        if (visibleNames.isEmpty()) return null
        val primaryName = join.name.takeIf { name ->
            visibleNames.any { it.text.equals(name, ignoreCase = true) }
        } ?: visibleNames.first().text
        val aliases = visibleNames
            .map { it.text }
            .distinctBy { it.lowercase() }
            .filterNot { it.equals(primaryName, ignoreCase = true) }
        return RawScopedEntity(
            key = join.key,
            name = primaryName,
            kind = kind,
            aliases = aliases,
            line = join.lines.lastOrNull { it.through.isPassed(cutoff) }?.text,
            profile = join.profiles.lastOrNull { it.through.isPassed(cutoff) }?.text,
            firstSpot = visibleNames.first().at,
        )
    }

    private fun resolveTies(
        ties: List<StoryTie>,
        cutoff: StoryGuideCutoff,
        byKey: Map<String, RawScopedEntity>,
        keyRemap: Map<String, String>,
    ): Map<String, List<ScopedStoryTie>> {
        val grouped = mutableMapOf<String, MutableList<ScopedStoryTie>>()
        val seenPairs = mutableSetOf<String>()
        for (tie in ties) {
            addResolvedTie(tie, cutoff, byKey, keyRemap, seenPairs, grouped)
        }
        return grouped
    }

    @Suppress("LongParameterList")
    private fun addResolvedTie(
        tie: StoryTie,
        cutoff: StoryGuideCutoff,
        byKey: Map<String, RawScopedEntity>,
        keyRemap: Map<String, String>,
        seenPairs: MutableSet<String>,
        grouped: MutableMap<String, MutableList<ScopedStoryTie>>,
    ) {
        if (!tie.at.isBeforeOrAt(cutoff)) return
        val resolvedA = keyRemap[tie.aKey] ?: tie.aKey
        val resolvedB = keyRemap[tie.bKey] ?: tie.bKey
        val entityA = byKey[resolvedA]
        val entityB = byKey[resolvedB]
        val dedupeKey = "$resolvedA|${tie.type}|$resolvedB"
        val pairOk = resolvedA != resolvedB && entityA != null && entityB != null
        if (!pairOk || !seenPairs.add(dedupeKey)) return
        val a = entityA ?: return
        val b = entityB ?: return

        val quotes = tie.quotes.filter { it.isBeforeOrAt(cutoff) }
        grouped.getOrPut(resolvedA) { mutableListOf() } += ScopedStoryTie(
            key = dedupeKey,
            label = tie.label,
            otherKey = b.key,
            otherName = b.name,
            otherKind = b.kind,
            outgoing = true,
            quotes = quotes,
        )
        grouped.getOrPut(resolvedB) { mutableListOf() } += ScopedStoryTie(
            key = dedupeKey,
            label = tie.label,
            otherKey = a.key,
            otherName = a.name,
            otherKind = a.kind,
            outgoing = false,
            quotes = quotes,
        )
    }
}

private fun StorySpot.isBeforeOrAt(cutoff: StoryGuideCutoff): Boolean = when (cutoff) {
    StoryGuideCutoff.NotStarted -> false
    StoryGuideCutoff.EndOfBook -> true
    is StoryGuideCutoff.Position ->
        section < cutoff.section || (section == cutoff.section && offset <= cutoff.offset)
}

private fun StoryThrough.isPassed(cutoff: StoryGuideCutoff): Boolean = when (cutoff) {
    StoryGuideCutoff.NotStarted -> false
    StoryGuideCutoff.EndOfBook -> true
    is StoryGuideCutoff.Position -> when {
        end -> section < cutoff.section
        offset != null -> section < cutoff.section || (section == cutoff.section && offset <= cutoff.offset)
        else -> section <= cutoff.section
    }
}
