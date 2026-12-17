package app.tfdn.lirelle.core.library.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** How a per-book session was spent. */
enum class BookSessionType { Read, Listen, Tts }

/** One chronological reading or listening session recorded for a book. */
data class BookSessionItem(
    val id: Long,
    val startedAt: Instant?,
    val endedAt: Instant?,
    val durationSeconds: Long,
    val progressDelta: Double?,
    val endProgress: Double?,
    val type: BookSessionType,
    val source: String?,
    val deviceLabel: String?,
    val attemptId: Long?,
)

/** Total reading/listening minutes on one calendar day for the per-book histogram. */
data class BookDailyMinutes(
    val day: LocalDate,
    val totalMinutes: Int,
)

/** Recorded end-of-day progress percentage (0..100) for the per-book progress curve. */
data class BookProgressPoint(
    val day: LocalDate,
    val endProgress: Double,
)

/** Reading time grouped by source/device bucket (e.g. `android`, `kobo`, `koreader`, `web`). */
data class BookSourceSlice(
    val bucket: String,
    val totalSeconds: Long,
    val totalSessions: Int,
)

/** Aggregated stats and chart series returned alongside a page of per-book sessions. */
data class BookSessionsStats(
    val totalSessions: Int,
    val totalSeconds: Long,
    val avgDurationSeconds: Long,
    val longestSessionSeconds: Long,
    val firstSessionAt: Instant?,
    val latestEndProgress: Double?,
    val paceProgressDelta: Double,
    val paceDurationSeconds: Long,
    val dailySummary: List<BookDailyMinutes>,
    val progressPoints: List<BookProgressPoint>,
    val bySource: List<BookSourceSlice>,
)

/** One page of per-book reading sessions and overall book session statistics. */
data class BookSessionsPage(
    val items: List<BookSessionItem>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val stats: BookSessionsStats,
)
