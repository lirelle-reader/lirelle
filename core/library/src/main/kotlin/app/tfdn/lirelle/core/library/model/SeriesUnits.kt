package app.tfdn.lirelle.core.library.model

/**
 * What a book is within its series: a collected volume, a single chapter, or a single issue.
 * Null means unclassified, which sorts, counts and filters with volumes so series without units
 * behave identically to before BookOrbit 3.11.0.
 */
enum class SeriesUnit {
    Volume,
    Chapter,
    Issue,
}

/**
 * The two unit classes exposed by BookOrbit's series filter (`GET /series/:id/books?unit=volume|chapter`).
 * Chapters and issues share the [Chapter] class; unclassified books belong to [Volume].
 */
enum class SeriesUnitClass(val wireValue: String) {
    Volume("volume"),
    Chapter("chapter"),
}

/** Parses a server `seriesUnit` / `unit` wire token, returning null when absent or unknown. */
fun parseSeriesUnit(raw: String?): SeriesUnit? = when (raw?.trim()?.lowercase()) {
    "volume" -> SeriesUnit.Volume
    "chapter" -> SeriesUnit.Chapter
    "issue" -> SeriesUnit.Issue
    else -> null
}

/** Whether a [SeriesUnit] belongs to the volume class or the chapter/issue class. */
fun SeriesUnit?.unitClass(): SeriesUnitClass = when (this) {
    SeriesUnit.Chapter, SeriesUnit.Issue -> SeriesUnitClass.Chapter
    SeriesUnit.Volume, null -> SeriesUnitClass.Volume
}

/**
 * Books per unit in a series. Unclassified books are counted in [volumes], matching BookOrbit's `unitCounts`.
 */
data class SeriesUnitCounts(
    val volumes: Int,
    val chapters: Int,
    val issues: Int,
) {
    /** Chapters and issues together, which share the Chapters/Issues tab. */
    val chapterAndIssueCount: Int get() = (chapters + issues).coerceAtLeast(0)

    /** Total count across all units. */
    val totalCount: Int get() = volumes.coerceAtLeast(0) + chapterAndIssueCount

    /** Whether the series contains any chapters or issues. */
    val hasChaptersOrIssues: Boolean get() = chapterAndIssueCount > 0

    /** Volumes and chapters/issues side by side: the only case where the series page shows unit filter chips. */
    val isMixed: Boolean get() = volumes > 0 && hasChaptersOrIssues

    /** A series holding only chapters or issues and no volumes. */
    val isChapterOnly: Boolean get() = volumes == 0 && hasChaptersOrIssues

    /** True when issues outnumber chapters so the chapter group is labelled "Issues" / "Numéros". */
    val prefersIssues: Boolean get() = issues > chapters
}

/**
 * Resolved owned and read counts for a series, accounting for BookOrbit's rule that a chapter-only
 * series reports chapter counts in `ownedVolumeCount` / `readVolumeCount` for older clients.
 */
data class SeriesUnitProgress(
    val ownedVolumes: Int,
    val readVolumes: Int,
    val ownedChapters: Int,
    val readChapters: Int,
) {
    val ownedTotal: Int get() = ownedVolumes + ownedChapters
    val readTotal: Int get() = readVolumes + readChapters
}

/** Raw server counts passed into [resolveSeriesUnitProgress]. */
data class RawSeriesCounts(
    val ownedVolumeCount: Int?,
    val readVolumeCount: Int?,
    val bookCount: Int,
    val readCount: Int,
    val unitCounts: SeriesUnitCounts?,
    val chapterReadCount: Int?,
)

/**
 * Computes coherent volume, chapter/issue, and total counts from a server's series fields.
 *
 * When [RawSeriesCounts.unitCounts] has no chapters/issues, behaves identically to pre-3.11.0 series counts.
 * When it is chapter/issue-only, avoids double-counting `ownedVolumeCount` / `readVolumeCount`.
 */
fun resolveSeriesUnitProgress(raw: RawSeriesCounts): SeriesUnitProgress {
    val hasVolumeCounts = raw.ownedVolumeCount != null && raw.readVolumeCount != null
    val baseOwned = if (hasVolumeCounts) raw.ownedVolumeCount else raw.bookCount
    val baseRead = if (hasVolumeCounts) raw.readVolumeCount else raw.readCount
    val unitCounts = raw.unitCounts
    if (unitCounts == null || !unitCounts.hasChaptersOrIssues) {
        return SeriesUnitProgress(
            ownedVolumes = baseOwned.coerceAtLeast(0),
            readVolumes = baseRead.coerceAtLeast(0),
            ownedChapters = 0,
            readChapters = 0,
        )
    }
    if (unitCounts.isChapterOnly) {
        val chapters = (raw.ownedVolumeCount ?: unitCounts.chapterAndIssueCount).coerceAtLeast(0)
        val readChapters = (raw.readVolumeCount ?: raw.chapterReadCount ?: raw.readCount).coerceIn(0, chapters)
        return SeriesUnitProgress(
            ownedVolumes = 0,
            readVolumes = 0,
            ownedChapters = chapters,
            readChapters = readChapters,
        )
    }
    val volumes = (raw.ownedVolumeCount ?: unitCounts.volumes).coerceAtLeast(0)
    val readVolumes = (raw.readVolumeCount ?: 0).coerceIn(0, volumes)
    val chapters = unitCounts.chapterAndIssueCount
    val readChapters = (raw.chapterReadCount ?: 0).coerceIn(0, chapters)
    return SeriesUnitProgress(
        ownedVolumes = volumes,
        readVolumes = readVolumes,
        ownedChapters = chapters,
        readChapters = readChapters,
    )
}

/**
 * Whether [title] already contains [token] as a standalone position token (e.g. `"Harbor of Lanterns, Vol. 3"`
 * contains `"Vol. 3"`, while `"#12"` does not match `"#1"`). Used to avoid printing `"Vol. 3 · ..., Vol. 3"`.
 */
fun titleContainsPositionToken(title: String, token: String): Boolean {
    if (title.isBlank() || token.isBlank()) return false
    val escaped = Regex.escape(token)
    val pattern = Regex("(?<![\\p{L}\\p{N}])$escaped(?![\\p{L}\\p{N}]|[.,]\\p{N})", RegexOption.IGNORE_CASE)
    return pattern.containsMatchIn(title)
}
