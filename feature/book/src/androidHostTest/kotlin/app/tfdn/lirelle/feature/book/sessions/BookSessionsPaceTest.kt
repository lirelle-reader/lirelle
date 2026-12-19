package app.tfdn.lirelle.feature.book.sessions

import app.tfdn.lirelle.core.library.model.BookDailyMinutes
import app.tfdn.lirelle.core.library.model.BookSessionsStats
import com.google.common.truth.Truth.assertThat
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.junit.Test

class BookSessionsPaceTest {

    private val today = LocalDate(2026, 12, 15)

    private fun baseStats(
        latestEndProgress: Double? = 60.0,
        paceProgressDelta: Double = 40.0,
        paceDurationSeconds: Long = 7200L,
        dailySummary: List<BookDailyMinutes> = listOf(
            BookDailyMinutes(today.minus(3, DateTimeUnit.DAY), 30),
            BookDailyMinutes(today.minus(2, DateTimeUnit.DAY), 30),
            BookDailyMinutes(today.minus(1, DateTimeUnit.DAY), 30),
            BookDailyMinutes(today, 30),
        ),
    ) = BookSessionsStats(
        totalSessions = 10,
        totalSeconds = 10800L,
        avgDurationSeconds = 1080L,
        longestSessionSeconds = 2400L,
        firstSessionAt = null,
        latestEndProgress = latestEndProgress,
        paceProgressDelta = paceProgressDelta,
        paceDurationSeconds = paceDurationSeconds,
        dailySummary = dailySummary,
        progressPoints = emptyList(),
        bySource = emptyList(),
    )

    @Test
    fun `estimates remaining time and finish date for in-progress book`() {
        val estimate = estimateBookPace(baseStats(), today)

        assertThat(estimate).isNotNull()
        // 40% left at 7200s / 40% = 7200s remaining; 30 min/day (1800s/day) => 4 days left
        assertThat(estimate!!.remainingSeconds).isEqualTo(7200L)
        assertThat(estimate.estimatedFinishDate).isEqualTo(today.plus(4, DateTimeUnit.DAY))
    }

    @Test
    fun `returns null for finished book or insufficient pace data`() {
        assertThat(estimateBookPace(baseStats(latestEndProgress = 100.0), today)).isNull()
        assertThat(estimateBookPace(baseStats(latestEndProgress = 0.5), today)).isNull()
        assertThat(estimateBookPace(baseStats(paceProgressDelta = 1.0), today)).isNull()
        assertThat(estimateBookPace(baseStats(paceDurationSeconds = 0L), today)).isNull()
    }

    @Test
    fun `fallback window without recent sessions uses full span denominator`() {
        // 28 entries of 30 min from today-34 .. today-7 (840 min over 35 days = 24 min/day = 1440 s/day).
        // 7200 s remaining / 1440 s/day = 5 days left.
        val older = (7..34).map { BookDailyMinutes(today.minus(it, DateTimeUnit.DAY), 30) }
        val estimate = estimateBookPace(baseStats(dailySummary = older), today)

        assertThat(estimate?.estimatedFinishDate).isEqualTo(today.plus(5, DateTimeUnit.DAY))
    }
}
