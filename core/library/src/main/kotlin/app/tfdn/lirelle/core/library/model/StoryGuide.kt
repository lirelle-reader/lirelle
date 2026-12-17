package app.tfdn.lirelle.core.library.model

import kotlin.time.Instant

/** A spine section indexed in a Story Guide. */
data class StorySection(
    val index: Int,
    val title: String?,
    val chars: Int,
)

/** A spot in the book's text where a name, reveal, or tie first appears. */
data class StorySpot(
    val section: Int,
    val offset: Int,
    val quote: String,
)

/**
 * A boundary through which a summary, line, or profile applies: either the end of spine
 * [section] (`end = true`) or a mid-section UTF-16 [offset] (`end = false`).
 */
data class StoryThrough(
    val section: Int,
    val end: Boolean,
    val offset: Int? = null,
)

/** Category of an entity in a Story Guide. Unknown kinds map to [Other]. */
enum class StoryEntityKind {
    Character,
    Place,
    Group,
    Event,
    Object,
    Idea,
    Other,
}

/** One name or alias of an entity, together with the spot where the book first uses it. */
data class StoryName(
    val text: String,
    val at: StorySpot,
)

/** A progressive one-line description or full profile valid once [through] has been passed. */
data class StoryTextEntry(
    val through: StoryThrough,
    val text: String,
)

/**
 * A secondary identity that merges into its parent [StoryEntity] once [revealAt] is reached.
 * Before [revealAt], it is presented as its own independent entity to avoid spoilers.
 */
data class StoryJoin(
    val key: String,
    val name: String,
    val names: List<StoryName>,
    val lines: List<StoryTextEntry>,
    val profiles: List<StoryTextEntry>,
    val revealAt: StorySpot,
)

/** A person, place, group, event, object, or idea tracked in a Story Guide. */
data class StoryEntity(
    val key: String,
    val name: String,
    val kind: StoryEntityKind,
    val names: List<StoryName>,
    val joins: List<StoryJoin>,
    val lines: List<StoryTextEntry>,
    val profiles: List<StoryTextEntry>,
)

/** A relationship between two entities or joins, revealed at [at]. */
data class StoryTie(
    val key: String,
    val aKey: String,
    val bKey: String,
    val type: String,
    val label: String,
    val at: StorySpot,
    val quotes: List<StorySpot>,
    val count: Int,
)

/** A chapter or section summary safe to display once [through] has been passed. */
data class StorySummary(
    val through: StoryThrough,
    val text: String,
)

/** A BookOrbit spoiler-free Story Guide for one book file. */
data class StoryGuide(
    val format: Int,
    val builtAt: Instant?,
    val language: String?,
    val sections: List<StorySection>,
    val entities: List<StoryEntity>,
    val ties: List<StoryTie>,
    val summaries: List<StorySummary>,
)
