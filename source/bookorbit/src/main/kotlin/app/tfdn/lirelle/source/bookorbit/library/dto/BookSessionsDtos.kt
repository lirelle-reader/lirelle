package app.tfdn.lirelle.source.bookorbit.library.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class BookSessionDeviceDto(
    val deviceId: String? = null,
    val model: String? = null,
    val name: String? = null,
)

@Serializable
internal data class BookSessionItemDto(
    val id: Long,
    val startedAt: String? = null,
    val endedAt: String? = null,
    val durationSeconds: Double = 0.0,
    val progressDelta: Double? = null,
    val endProgress: Double? = null,
    val format: String? = null,
    val source: String? = null,
    val attemptId: Long? = null,
    val sessionType: String? = null,
    val device: BookSessionDeviceDto? = null,
)

@Serializable
internal data class BookDailyMinutesDto(
    val day: String,
    val totalMinutes: Double = 0.0,
)

@Serializable
internal data class BookProgressPointDto(
    val day: String,
    val endProgress: Double = 0.0,
)

@Serializable
internal data class BookSourceSliceDto(
    val bucket: String,
    val totalSeconds: Double = 0.0,
    val totalSessions: Int = 0,
)

@Serializable
internal data class BookSessionsStatsDto(
    val totalSessions: Int = 0,
    val totalSeconds: Double = 0.0,
    val avgDurationSeconds: Double = 0.0,
    val longestSessionSeconds: Double = 0.0,
    val firstSessionAt: String? = null,
    val latestEndProgress: Double? = null,
    val paceProgressDelta: Double = 0.0,
    val paceDurationSeconds: Double = 0.0,
    val dailySummary: List<BookDailyMinutesDto> = emptyList(),
    val progressSummary: List<BookProgressPointDto> = emptyList(),
    val bySource: List<BookSourceSliceDto> = emptyList(),
)

@Serializable
internal data class BookSessionsPageDto(
    val items: List<BookSessionItemDto> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 25,
    val stats: BookSessionsStatsDto = BookSessionsStatsDto(),
)
