package app.tfdn.lirelle.source.audiobookshelf.history

import app.tfdn.lirelle.core.history.model.HistoryPeriod
import app.tfdn.lirelle.core.history.model.ReadOutcome
import app.tfdn.lirelle.core.history.model.ReadRecord
import app.tfdn.lirelle.core.history.model.ReadingSummary
import app.tfdn.lirelle.core.history.model.ReadingTotals
import app.tfdn.lirelle.core.history.model.SeriesRef
import app.tfdn.lirelle.source.audiobookshelf.library.AbsBooks
import app.tfdn.lirelle.source.audiobookshelf.library.AbsCovers
import app.tfdn.lirelle.source.audiobookshelf.library.AbsReadings
import app.tfdn.lirelle.source.audiobookshelf.library.asReadId
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsListeningStatsDto
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val MillisPerSecond = 1000.0

/**
 * The account's finished books, newest finish first: a finished record of a book, never a podcast episode's. The
 * server keeps one record per item, so a book is one record whatever the times it was finished.
 */
internal fun List<AbsMediaProgressDto>.finishedBooks(): List<AbsMediaProgressDto> =
    filter { it.isFinished && it.episodeId == null }.sortedByDescending { it.finishedAt ?: it.lastUpdate ?: 0L }

/**
 * Turns finished records into the History's rows and sums (spec §6), naming each book as the app names it, against
 * the server at [serverUrl]; the days are told in [zone], the device's calendar.
 */
internal class AbsFinished(serverUrl: String, private val zone: TimeZone) {

    private val books = AbsBooks(serverUrl)
    private val covers = AbsCovers(serverUrl)

    /**
     * The rows of [records], in their order; a record whose item is not in [items] (gone, or not visible) is left
     * out. A row's time is what [stats] holds of listening to its item, none for a book never listened to (an ebook
     * read leaves no trace on the server).
     */
    fun rows(
        records: List<AbsMediaProgressDto>,
        items: Map<String, AbsItemDto>,
        stats: AbsListeningStatsDto,
    ): List<ReadRecord> {
        val readings = AbsReadings.of(records)
        return records.mapNotNull { record ->
            val item = items[record.libraryItemId] ?: return@mapNotNull null
            val summary = books.summary(item, readings)
            ReadRecord(
                id = record.libraryItemId.asReadId(),
                bookId = summary.id,
                title = summary.title,
                authors = summary.authors,
                series = summary.series?.let { SeriesRef(it.name, it.index) },
                coverUrl = summary.coverUrl,
                detailCoverUrl = covers.page(item),
                startedOn = record.startedAt?.let(::dayOf),
                endedOn = (record.finishedAt ?: record.lastUpdate)?.let(::dayOf),
                outcome = ReadOutcome.Completed,
                readNumber = null,
                progressPercent = null,
                sessions = null,
                duration = stats.items[record.libraryItemId]?.let { seconds(it.timeListening) },
                rating = null,
                highlightCount = 0,
                journalCount = 0,
                removed = false,
            )
        }
    }

    /**
     * The summary of [period] from the [rows] of every finished book and the statistics' days: the years with a
     * finished book, newest first; the books finished in the period; the days the account listened in it and their
     * time. The server gives no pages, rating, goal nor records.
     */
    fun summary(rows: List<ReadRecord>, stats: AbsListeningStatsDto, period: HistoryPeriod): ReadingSummary {
        val years = rows.mapNotNull { it.endedOn?.year }.distinct().sortedDescending()
        val finished = rows.count { period.year == null || it.endedOn?.year == period.year }
        val days = stats.days.filter { (day, seconds) ->
            seconds > 0.0 && (period.year == null || day.startsWith("${period.year}-"))
        }
        return ReadingSummary(
            years = years,
            totals = ReadingTotals(
                reads = finished,
                books = finished,
                pages = 0,
                daysRead = days.size,
                duration = seconds(days.values.sum()),
                averageRating = null,
            ),
            goal = null,
            records = emptyList(),
        )
    }

    private fun dayOf(millis: Long): LocalDate = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).date

    private fun seconds(value: Double): Duration = (value * MillisPerSecond).toLong().milliseconds
}
