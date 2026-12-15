package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.BookDailyMinutes
import app.tfdn.lirelle.core.library.model.BookProgressPoint
import app.tfdn.lirelle.core.library.model.BookSessionItem
import app.tfdn.lirelle.core.library.model.BookSessionType
import app.tfdn.lirelle.core.library.model.BookSessionsPage
import app.tfdn.lirelle.core.library.model.BookSessionsStats
import app.tfdn.lirelle.core.library.model.BookSourceSlice
import app.tfdn.lirelle.source.bookorbit.library.dto.BookSessionItemDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BookSessionsPageDto
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val MaxPercent = 100.0
private val AudioFormats = setOf("m4b", "m4a", "mp3", "ogg", "opus", "flac", "aac", "wav", "audiobook")

internal fun BookSessionsPageDto.toModel(): BookSessionsPage = BookSessionsPage(
    items = items.map(BookSessionItemDto::toModel),
    total = total,
    page = page,
    pageSize = pageSize,
    stats = BookSessionsStats(
        totalSessions = stats.totalSessions,
        totalSeconds = stats.totalSeconds.roundToLong().coerceAtLeast(0L),
        avgDurationSeconds = stats.avgDurationSeconds.roundToLong().coerceAtLeast(0L),
        longestSessionSeconds = stats.longestSessionSeconds.roundToLong().coerceAtLeast(0L),
        firstSessionAt = stats.firstSessionAt?.let(::parseSessionInstant),
        latestEndProgress = stats.latestEndProgress,
        paceProgressDelta = stats.paceProgressDelta,
        paceDurationSeconds = stats.paceDurationSeconds.roundToLong().coerceAtLeast(0L),
        dailySummary = stats.dailySummary.mapNotNull { entry ->
            parseSessionDate(entry.day)?.let { day ->
                BookDailyMinutes(day = day, totalMinutes = entry.totalMinutes.roundToInt().coerceAtLeast(0))
            }
        },
        progressPoints = stats.progressSummary.mapNotNull { entry ->
            parseSessionDate(entry.day)?.let { day ->
                BookProgressPoint(day = day, endProgress = entry.endProgress.coerceIn(0.0, MaxPercent))
            }
        },
        bySource = stats.bySource
            .map { slice ->
                BookSourceSlice(
                    bucket = slice.bucket,
                    totalSeconds = slice.totalSeconds.roundToLong().coerceAtLeast(0L),
                    totalSessions = slice.totalSessions,
                )
            }
            .filter { it.totalSeconds > 0L },
    ),
)

private fun BookSessionItemDto.toModel(): BookSessionItem = BookSessionItem(
    id = id,
    startedAt = startedAt?.let(::parseSessionInstant),
    endedAt = endedAt?.let(::parseSessionInstant),
    durationSeconds = durationSeconds.roundToLong().coerceAtLeast(0L),
    progressDelta = progressDelta,
    endProgress = endProgress?.coerceIn(0.0, MaxPercent),
    type = resolveSessionType(sessionType, format),
    source = source,
    deviceLabel = device?.name?.takeIf { it.isNotBlank() } ?: device?.model?.takeIf { it.isNotBlank() },
    attemptId = attemptId,
)

private fun resolveSessionType(sessionType: String?, format: String?): BookSessionType = when (sessionType) {
    "listen" -> BookSessionType.Listen
    "tts" -> BookSessionType.Tts
    "read" -> BookSessionType.Read
    else -> if (format?.lowercase() in AudioFormats) BookSessionType.Listen else BookSessionType.Read
}

private fun parseSessionDate(raw: String): LocalDate? = try {
    LocalDate.parse(raw)
} catch (_: DateTimeParseException) {
    null
}

private fun parseSessionInstant(raw: String): Instant? = try {
    Instant.parse(raw)
} catch (_: DateTimeParseException) {
    null
}
