package app.tfdn.lirelle.feature.book.sessions

import app.tfdn.lirelle.core.library.model.BookSessionsStats
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.roundToLong

private const val MinProgressForEstimate = 1.0
private const val MaxProgressForEstimate = 99.5
private const val FullPercent = 100.0
private const val MinPaceProgressDelta = 2.0
private const val PaceWindowDays = 7L
private const val SecondsPerMinute = 60.0
private const val MinRemainingSeconds = 60L
private const val MinDailySecondsForEta = 60.0
private const val MaxEtaDays = 365L

/** Estimated remaining time and projected finish date for an in-progress book. */
internal data class BookPaceEstimate(
    val remainingSeconds: Long,
    val estimatedFinishDate: LocalDate?,
)

/**
 * Estimates remaining reading time and projected completion date from [stats].
 * Returns null when the book is already finished, barely started, or lacks reliable pace data.
 */
internal fun estimateBookPace(
    stats: BookSessionsStats,
    today: LocalDate = LocalDate.now(),
): BookPaceEstimate? {
    val progress = stats.latestEndProgress
    val valid = progress != null &&
        progress in MinProgressForEstimate..MaxProgressForEstimate &&
        stats.paceProgressDelta >= MinPaceProgressDelta &&
        stats.paceDurationSeconds > 0L
    if (!valid || progress == null) return null

    val secondsPerPercent = stats.paceDurationSeconds.toDouble() / stats.paceProgressDelta
    val remainingSeconds = ((FullPercent - progress) * secondsPerPercent)
        .roundToLong()
        .coerceAtLeast(MinRemainingSeconds)

    val windowStart = today.minusDays(PaceWindowDays - 1)
    val recentEntries = stats.dailySummary.filter { !it.day.isBefore(windowStart) && !it.day.isAfter(today) }
    val activeEntries = recentEntries.ifEmpty { stats.dailySummary.filter { !it.day.isAfter(today) } }
    if (activeEntries.isEmpty()) return BookPaceEstimate(remainingSeconds, estimatedFinishDate = null)

    val firstDay = activeEntries.minOf { it.day }
    val rawSpanDays = (ChronoUnit.DAYS.between(firstDay, today) + 1L).coerceAtLeast(1L)
    val spanDays = if (recentEntries.isNotEmpty()) rawSpanDays.coerceAtMost(PaceWindowDays) else rawSpanDays
    val totalWindowSeconds = activeEntries.sumOf { it.totalMinutes }.toDouble() * SecondsPerMinute
    val avgDailySeconds = totalWindowSeconds / spanDays.toDouble()
    val finishDate = if (avgDailySeconds >= MinDailySecondsForEta) {
        val daysLeft = ceil(remainingSeconds.toDouble() / avgDailySeconds).toLong().coerceIn(1L, MaxEtaDays)
        today.plusDays(daysLeft)
    } else {
        null
    }
    return BookPaceEstimate(remainingSeconds = remainingSeconds, estimatedFinishDate = finishDate)
}
