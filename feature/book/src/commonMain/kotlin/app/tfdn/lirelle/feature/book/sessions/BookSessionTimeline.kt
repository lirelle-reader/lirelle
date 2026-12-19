package app.tfdn.lirelle.feature.book.sessions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.library.model.BookSessionItem
import app.tfdn.lirelle.core.library.model.BookSessionType
import app.tfdn.lirelle.feature.book.currentLocaleTag
import app.tfdn.lirelle.feature.book.formatShortTime
import app.tfdn.lirelle.feature.book.formatWeekdayShortDate
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.sessions_day_today
import app.tfdn.lirelle.feature.book.resources.sessions_day_yesterday
import app.tfdn.lirelle.feature.book.resources.sessions_duration_hours_minutes
import app.tfdn.lirelle.feature.book.resources.sessions_duration_less_than_minute
import app.tfdn.lirelle.feature.book.resources.sessions_duration_minutes
import app.tfdn.lirelle.feature.book.resources.sessions_progress_end
import app.tfdn.lirelle.feature.book.resources.sessions_progress_range
import app.tfdn.lirelle.feature.book.resources.sessions_source_android
import app.tfdn.lirelle.feature.book.resources.sessions_source_ios
import app.tfdn.lirelle.feature.book.resources.sessions_source_kobo
import app.tfdn.lirelle.feature.book.resources.sessions_source_koreader
import app.tfdn.lirelle.feature.book.resources.sessions_source_manual
import app.tfdn.lirelle.feature.book.resources.sessions_source_watchos
import app.tfdn.lirelle.feature.book.resources.sessions_source_web
import app.tfdn.lirelle.feature.book.resources.sessions_type_listen
import app.tfdn.lirelle.feature.book.resources.sessions_type_read
import app.tfdn.lirelle.feature.book.resources.sessions_type_tts
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.stringResource

private val LightReadAccent = Color(0xFF1F2A55)
private val DarkReadAccent = Color(0xFF9EB4EE)
private val LightListenAccent = Color(0xFFA45B16)
private val DarkListenAccent = Color(0xFFF0A76E)
private const val TimelineDarkThreshold = 0.5f
private const val SecondsPerMinute = 60L

/** Day-grouped vertical timeline of reading and listening sessions. */
@Composable
internal fun BookSessionTimeline(
    items: List<BookSessionItem>,
    modifier: Modifier = Modifier,
) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = remember { Clock.System.todayIn(zone) }
    val localeTag = currentLocaleTag()

    val grouped = remember(items, zone) {
        items.groupBy { it.startedAt?.toLocalDateTime(zone)?.date }
            .entries
            .toList()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        grouped.forEach { (day, dayItems) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (day != null) {
                    DayGroupBanner(
                        day = day,
                        today = today,
                        totalSeconds = dayItems.sumOf { it.durationSeconds },
                        count = dayItems.size,
                        localeTag = localeTag,
                    )
                }
                Column {
                    dayItems.forEachIndexed { idx, session ->
                        SessionTimelineRow(
                            session = session,
                            localeTag = localeTag,
                            showConnector = idx < dayItems.lastIndex,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayGroupBanner(
    day: LocalDate,
    today: LocalDate,
    totalSeconds: Long,
    count: Int,
    localeTag: String,
) {
    val relative = when (day) {
        today -> stringResource(Res.string.sessions_day_today)
        today.minus(1, DateTimeUnit.DAY) -> stringResource(Res.string.sessions_day_yesterday)
        else -> null
    }
    val dateLabel = formatWeekdayShortDate(day, localeTag)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (relative != null) {
                    Text(text = relative, style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(text = dateLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatSessionDuration(totalSeconds),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionTimelineRow(
    session: BookSessionItem,
    localeTag: String,
    showConnector: Boolean,
) {
    val accent = sessionAccentColor(session.type)
    val timeText = session.startedAt?.let { formatShortTime(it, localeTag) }.orEmpty()
    val title = sessionTitle(session.type, formatSessionDuration(session.durationSeconds))
    val sourceText = session.deviceLabel ?: session.source?.let { sourceLabel(it) }
    val metaLine = listOfNotNull(sourceText, formatProgressRange(session.endProgress, session.progressDelta))
        .joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = timeText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(46.dp)
                .padding(top = 8.dp),
        )
        SessionTimelineAxis(type = session.type, accent = accent, showConnector = showConnector)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                session.endProgress?.let { endPct ->
                    Text(
                        text = stringResource(Res.string.sessions_progress_end, endPct.roundToInt()),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            session.endProgress?.let { endPct ->
                MiniPositionBar(percent = (endPct / 100.0).toFloat().coerceIn(0f, 1f), dotColor = accent)
            }
        }
    }
}

@Composable
private fun sessionAccentColor(type: BookSessionType): Color {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < TimelineDarkThreshold
    val isAudio = type == BookSessionType.Listen || type == BookSessionType.Tts
    return when {
        isAudio && isDark -> DarkListenAccent
        isAudio -> LightListenAccent
        isDark -> DarkReadAccent
        else -> LightReadAccent
    }
}

@Composable
private fun sessionTitle(type: BookSessionType, durationText: String): String = when (type) {
    BookSessionType.Read -> stringResource(Res.string.sessions_type_read, durationText)
    BookSessionType.Listen -> stringResource(Res.string.sessions_type_listen, durationText)
    BookSessionType.Tts -> stringResource(Res.string.sessions_type_tts, durationText)
}

@Composable
private fun SessionTimelineAxis(type: BookSessionType, accent: Color, showConnector: Boolean) {
    Column(
        modifier = Modifier.width(30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = when (type) {
                    BookSessionType.Read -> Icons.AutoMirrored.Outlined.MenuBook
                    BookSessionType.Listen -> Icons.Outlined.Headphones
                    BookSessionType.Tts -> Icons.Outlined.RecordVoiceOver
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
        }
        if (showConnector) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

@Composable
private fun MiniPositionBar(percent: Float, dotColor: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .height(8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(percent.coerceIn(0.02f, 1f)),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .offset(x = 2.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
    }
}

@Composable
private fun formatProgressRange(endProgress: Double?, delta: Double?): String? {
    if (endProgress == null) return null
    val endPct = endProgress.roundToInt().coerceIn(0, 100)
    if (delta == null) return null
    val startPct = (endProgress - delta).roundToInt().coerceIn(0, 100)
    return stringResource(Res.string.sessions_progress_range, startPct, endPct)
}

@Composable
internal fun formatSessionDuration(seconds: Long): String {
    if (seconds < SecondsPerMinute) return stringResource(Res.string.sessions_duration_less_than_minute)
    val totalMinutes = seconds / SecondsPerMinute
    val hours = totalMinutes / SecondsPerMinute
    val minutes = totalMinutes % SecondsPerMinute
    return if (hours > 0L) {
        stringResource(Res.string.sessions_duration_hours_minutes, hours, minutes.toString().padStart(2, '0'))
    } else {
        stringResource(Res.string.sessions_duration_minutes, minutes)
    }
}

@Composable
internal fun sourceLabel(source: String): String = when (source.lowercase()) {
    "android" -> stringResource(Res.string.sessions_source_android)
    "ios" -> stringResource(Res.string.sessions_source_ios)
    "watchos" -> stringResource(Res.string.sessions_source_watchos)
    "kobo" -> stringResource(Res.string.sessions_source_kobo)
    "koreader" -> stringResource(Res.string.sessions_source_koreader)
    "web", "bookorbit" -> stringResource(Res.string.sessions_source_web)
    "manual" -> stringResource(Res.string.sessions_source_manual)
    else -> source
}
