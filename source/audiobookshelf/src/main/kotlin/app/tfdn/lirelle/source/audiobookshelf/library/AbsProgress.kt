package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The account's reading of one book.
 *
 * @property percent the furthest of the audio's and the ebook's progress, 0 to 100; null when neither has moved.
 * @property lastUpdate when the progress last moved; [startedAt] when the reading began.
 * @property ebookPercent the ebook's progress alone, 0 to 100; null when the ebook has not moved.
 * @property listened whether the audio has moved: a place in it, or a progress.
 */
internal data class AbsReading(
    val state: ReadState,
    val percent: Int?,
    val lastUpdate: Instant?,
    val startedAt: Instant?,
    val ebookPercent: Int?,
    val listened: Boolean,
) {
    /**
     * The progress of a book that is [item], as its Read side shows it (the book page's ring, the Continue card's
     * button, a tile's bar: the primary file's): the ebook's for an item whose ebook Lirelle reads, whatever its
     * audio says, which its Listen side shows; the furthest of the record for any other (an audiobook, a comic).
     */
    fun percentOf(item: AbsItemDto): Int? = if (AbsFormats.readsEbook(item)) ebookPercent else percent
}

/** The account's readings of its books, by item id. A book with no record of its own is unread. */
internal class AbsReadings private constructor(private val byItem: Map<String, AbsReading>) {

    /** How many books the account has a record of. */
    val size: Int get() = byItem.size

    /** The reading of the item [itemId]; null when the account has none. */
    fun of(itemId: String): AbsReading? = byItem[itemId]

    /** The read state of the item [itemId]: unread without a record. */
    fun state(itemId: String): ReadState = of(itemId)?.state ?: ReadState.Unread

    /** These readings with [record] in the place of its item's; a podcast episode's record is no book's. */
    fun with(record: AbsMediaProgressDto): AbsReadings =
        if (record.episodeId != null) this else AbsReadings(byItem + (record.libraryItemId to record.reading()))

    companion object {
        /** No reading at all. */
        val None = AbsReadings(emptyMap())

        /**
         * The readings the account's [records] say, as the server's own filters and shelves tell them: a finished
         * record is a book read; one not finished whose audio or ebook has moved a book being read (`in-progress`,
         * Continue); one not finished at nothing yet a book not started (`not-started`), unread. A podcast
         * episode's record ([AbsMediaProgressDto.episodeId] set) is no book's.
         */
        fun of(records: List<AbsMediaProgressDto>): AbsReadings = AbsReadings(
            records.filter { it.episodeId == null }.associate { it.libraryItemId to it.reading() },
        )
    }
}

/**
 * The account's progress, all of it in one answer ([read], `GET api/me`), merged into every list. What was read is
 * kept [Freshness] long by the clock [now], so that one screen's load, which asks it for each of its lists, makes
 * one call; asked again later, it is read again. A pull to refresh names its refresh ([AbsWholeLibrary.Refresh]):
 * what was read before it is read again once for it, then kept. Asked by several at once, it is read once. A read
 * that fails is thrown to whoever asked, and nothing is kept of it.
 */
class AbsProgress internal constructor(
    private val read: suspend () -> List<AbsMediaProgressDto>,
    private val now: () -> Instant,
) {
    private val lock = Mutex()
    private var known: AbsReadings? = null
    private var readAt: Instant = Instant.DISTANT_PAST
    private var readFor: AbsWholeLibrary.Refresh? = null

    /** The account's readings, as read less than [Freshness] ago (and for [refresh], when given), or now. */
    internal suspend fun readings(refresh: AbsWholeLibrary.Refresh? = null): AbsReadings = lock.withLock {
        val asked = now()
        known?.takeIf { asked - readAt <= Freshness && (refresh == null || readFor === refresh) }
            ?: AbsReadings.of(read()).also {
                known = it
                readAt = asked
                readFor = refresh
            }
    }

    /**
     * What the server holds of one book after this device wrote it: put into what was read, so that the screens the
     * change signal refreshes see it without reading the whole progress again. Nothing is kept when nothing was
     * read, and what was read is not made fresher: it is read again when it would have been.
     */
    internal suspend fun remember(record: AbsMediaProgressDto) = lock.withLock { known = known?.with(record) }
}

/** How long the account's progress, once read, stands for what the server holds. */
private val Freshness: Duration = 10.seconds

private const val FullPercent = 100

private fun AbsMediaProgressDto.reading(): AbsReading {
    val furthest = maxOf(progress ?: 0.0, ebookProgress ?: 0.0)
    val moved = (currentTime ?: 0.0) > 0.0 || furthest > 0.0
    return AbsReading(
        state = when {
            isFinished -> ReadState.Read
            moved -> ReadState.Reading
            else -> ReadState.Unread
        },
        percent = furthest.percent(),
        lastUpdate = lastUpdate?.let(Instant::fromEpochMilliseconds),
        startedAt = startedAt?.let(Instant::fromEpochMilliseconds),
        ebookPercent = (ebookProgress ?: 0.0).percent(),
        listened = (currentTime ?: 0.0) > 0.0 || (progress ?: 0.0) > 0.0,
    )
}

/** This fraction as a percentage, 0 to 100; null at 0. */
private fun Double.percent(): Int? = (this * FullPercent).toInt().coerceIn(0, FullPercent).takeIf { it > 0 }
