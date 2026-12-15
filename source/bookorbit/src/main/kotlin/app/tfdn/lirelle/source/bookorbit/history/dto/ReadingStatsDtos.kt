package app.tfdn.lirelle.source.bookorbit.history.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class DurationBreakdownDto(
    val totalSeconds: Double = 0.0,
    val readingSeconds: Double = 0.0,
    val listeningSeconds: Double = 0.0,
)

@Serializable
internal data class ActivityDayPointDto(
    val day: String,
    val totalSeconds: Double = 0.0,
    val readingSeconds: Double = 0.0,
    val listeningSeconds: Double = 0.0,
    val sessionsCount: Int = 0,
)

@Serializable
internal data class ActivityCalendarDto(
    val year: Int,
    val availableYears: List<Int> = emptyList(),
    val days: List<ActivityDayPointDto> = emptyList(),
)

@Serializable
internal data class ActivitySnapshotDto(
    val today: DurationBreakdownDto = DurationBreakdownDto(),
    val lastSevenDays: DurationBreakdownDto = DurationBreakdownDto(),
    val previousSevenDays: DurationBreakdownDto = DurationBreakdownDto(),
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val completedBooksYtd: Int = 0,
)

@Serializable
internal data class ActivityGoalDto(
    val year: Int,
    val goalBooks: Int? = null,
    val completedBooks: Int = 0,
    val projectedBooks: Double = 0.0,
    val status: String? = null,
)

@Serializable
internal data class ActivityWeekdayDto(
    val dayOfWeek: Int,
    val averageSeconds: Double = 0.0,
    val sessionsCount: Int = 0,
)

@Serializable
internal data class ActivityRhythmDto(
    val weekdays: List<ActivityWeekdayDto> = emptyList(),
    val favoriteDayOfWeek: Int? = null,
    val peakHour: Int? = null,
)

@Serializable
internal data class ActivityOverviewDto(
    val snapshot: ActivitySnapshotDto = ActivitySnapshotDto(),
    val calendar: ActivityCalendarDto,
    val goal: ActivityGoalDto,
    val rhythm: ActivityRhythmDto = ActivityRhythmDto(),
)

@Serializable
internal data class ActivityDaySessionDto(
    val id: Long,
    val bookId: Long,
    val bookTitle: String? = null,
    val mediaBucket: String = "reading",
    val startedAt: String? = null,
    val durationOnDaySeconds: Double = 0.0,
    val progressDelta: Double? = null,
)

@Serializable
internal data class ActivityDayDetailDto(
    val day: String,
    val totals: ActivityDayPointDto,
    val sessions: List<ActivityDaySessionDto> = emptyList(),
)

@Serializable
internal data class ActivityGenreItemDto(
    val genre: String,
    val totalSeconds: Double = 0.0,
)

@Serializable
internal data class ActivityGenreTimeDto(
    val totalSeconds: Double = 0.0,
    val genres: List<ActivityGenreItemDto> = emptyList(),
)
