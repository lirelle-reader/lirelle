package app.tfdn.lirelle.core.history.model

import app.tfdn.lirelle.core.ids.BookId
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** Reading vs listening duration breakdown in seconds. */
data class DurationBreakdown(
    val totalSeconds: Long,
    val readingSeconds: Long,
    val listeningSeconds: Long,
)

/** One day's aggregated activity point for the annual heatmap calendar. */
data class ActivityDayPoint(
    val day: LocalDate,
    val totalSeconds: Long,
    val readingSeconds: Long,
    val listeningSeconds: Long,
    val sessionsCount: Int,
)

/** One calendar year of daily activity points. */
data class ActivityCalendar(
    val year: Int,
    val availableYears: List<Int>,
    val days: List<ActivityDayPoint>,
)

/** Pace status against the user's annual reading goal. */
enum class GoalPaceStatus { Ahead, OnPace, Behind }

/** Progress and projection toward the user's annual book goal. */
data class ActivityGoal(
    val year: Int,
    val goalBooks: Int?,
    val completedBooks: Int,
    val projectedBooks: Int,
    val status: GoalPaceStatus?,
)

/** Average daily reading/listening time for one weekday (0 = Sunday .. 6 = Saturday). */
data class WeekdayRhythm(
    val dayOfWeek: Int,
    val averageSeconds: Long,
    val sessionsCount: Int,
)

/** Weekly rhythm summary across the server's activity window. */
data class ActivityRhythm(
    val weekdays: List<WeekdayRhythm>,
    val favoriteDayOfWeek: Int?,
    val peakHour: Int?,
)

/** Top-level activity overview returned by the server. */
data class ActivityOverview(
    val today: DurationBreakdown,
    val lastSevenDays: DurationBreakdown,
    val previousSevenDays: DurationBreakdown,
    val currentStreak: Int,
    val longestStreak: Int,
    val completedBooksYtd: Int,
    val calendar: ActivityCalendar,
    val goal: ActivityGoal,
    val rhythm: ActivityRhythm,
)

/** One reading or listening session recorded on a specific calendar day. */
data class DaySessionItem(
    val id: Long,
    val bookId: BookId,
    val bookTitle: String?,
    val isListening: Boolean,
    val startedAt: Instant?,
    val durationSeconds: Long,
    val progressDelta: Double?,
)

/** Detailed breakdown of all reading/listening sessions on one local day. */
data class ActivityDayDetail(
    val day: LocalDate,
    val totalSeconds: Long,
    val readingSeconds: Long,
    val listeningSeconds: Long,
    val sessionsCount: Int,
    val sessions: List<DaySessionItem>,
)

/** Time spent reading/listening in one genre. */
data class GenreTimeItem(
    val genre: String,
    val totalSeconds: Long,
)

/** Aggregated reading time by genre. */
data class GenreTimeBreakdown(
    val totalSeconds: Long,
    val genres: List<GenreTimeItem>,
)
