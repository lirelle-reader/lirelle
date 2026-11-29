package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What this profile knows of the ebook's place of one item: its [version] (location and progress, as text), [since]
 * when that version stands (when this profile wrote it, or the record's date when it first saw it, never later than
 * then), and whether this profile [wrote] it.
 */
internal data class AbsEbookSight(val version: String, val since: Instant, val wrote: Boolean)

/**
 * The ebook versions this profile knows of each item, read with its place or written. The reader's contract gives a
 * place no version to be written over: the source keeps, per item, the version it last saw or wrote, since when it
 * stands and whether it is its own, so that a place sent late is set aside when the ebook's place moved elsewhere
 * after it was made, and not when only the audio moved (an audio write moves the record's date and leaves the
 * version as it was). A reading that set off before one of this profile's writes landed is not taken for what the
 * record holds: it may be the version from before the write. Safe from any thread.
 */
internal class AbsEbookVersions(private val now: () -> Instant) {
    private val lock = Mutex()
    private val byItem = HashMap<String, AbsEbookSight>()
    private val writes = HashMap<String, Int>()

    /** What a reading of the record of [itemId] that sets off now is told apart by: the writes landed so far. */
    suspend fun ticket(itemId: String): Int = lock.withLock { writes[itemId] ?: 0 }

    /**
     * What the record of [itemId], read with [ticket], holds of the ebook's place: the sight kept when it is the
     * same version; else a new one, dated by the record and never later than now, kept unless one of this profile's
     * writes landed since the reading set off.
     */
    suspend fun saw(itemId: String, record: AbsMediaProgressDto?, ticket: Int): AbsEbookSight = lock.withLock {
        val version = record.versionText
        byItem[itemId]?.takeIf { it.version == version }?.let { return@withLock it }
        val at = now()
        val dated = record?.lastUpdate?.let(Instant::ofEpochMilli)?.takeIf { it.isBefore(at) } ?: at
        val sight = AbsEbookSight(version, dated, wrote = false)
        if ((writes[itemId] ?: 0) == ticket) byItem[itemId] = sight
        sight
    }

    /** This profile wrote the ebook's place of [itemId]: [version] is the one the record holds now, [at] its date. */
    suspend fun wrote(itemId: String, version: String, at: Instant) = lock.withLock {
        writes[itemId] = (writes[itemId] ?: 0) + 1
        byItem[itemId] = AbsEbookSight(version, at, wrote = true)
    }

    /**
     * The ebook version of [this] record: no record and a record without an ebook place (one a listening made) are
     * the same, no place at all.
     */
    private val AbsMediaProgressDto?.versionText: String
        get() = this?.takeIf { it.hasEbookPlace }?.ebookVersion ?: NoPlace

    private companion object {
        /** The version of no ebook place: an ebook version of a place is never empty. */
        const val NoPlace = ""
    }
}
