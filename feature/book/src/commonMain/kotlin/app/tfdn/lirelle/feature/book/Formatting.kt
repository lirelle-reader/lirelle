package app.tfdn.lirelle.feature.book

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.library.model.formatRating
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.duration_hours_minutes
import app.tfdn.lirelle.feature.book.resources.duration_minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

private const val SecondsPerMinute = 60L
private const val MinutesPerHour = 60L

internal data class DurationParts(val hours: Long, val minutes: Long)

internal fun durationParts(seconds: Long): DurationParts {
    val minutes = seconds / SecondsPerMinute
    return DurationParts(hours = minutes / MinutesPerHour, minutes = minutes % MinutesPerHour)
}

internal expect fun dateText(instant: Instant, localeTag: String): String

internal expect fun formatShortDate(date: LocalDate, localeTag: String): String

internal expect fun formatWeekdayShortDate(date: LocalDate, localeTag: String): String

internal expect fun formatShortTime(instant: Instant, localeTag: String): String

/** The name of a language code such as "fr" or "en-GB", or the code itself when unknown. */
internal expect fun languageName(code: String, localeTag: String): String

internal fun ratingText(rating: Float, localeTag: String): String = formatRating(rating, localeTag)

@Composable
internal expect fun currentLocaleTag(): String

@Composable
internal fun durationText(seconds: Long): String {
    val parts = durationParts(seconds)
    return if (parts.hours > 0) {
        stringResource(Res.string.duration_hours_minutes, parts.hours, parts.minutes.toString().padStart(2, '0'))
    } else {
        stringResource(Res.string.duration_minutes, parts.minutes)
    }
}

@Composable
internal expect fun sizeText(bytes: Long): String
