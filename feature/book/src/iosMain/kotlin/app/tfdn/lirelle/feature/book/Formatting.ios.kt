package app.tfdn.lirelle.feature.book

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.ids.platform.defaultLocaleTag
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleDecimal
import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localeWithLocaleIdentifier
import platform.Foundation.localizedStringForLanguageCode

private const val MillisPerSecond = 1000.0
private const val NoonHour = 12L

internal actual fun dateText(instant: Instant, localeTag: String): String {
    val date = NSDate.dateWithTimeIntervalSince1970(instant.toEpochMilliseconds().toDouble() / MillisPerSecond)
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
        dateStyle = NSDateFormatterMediumStyle
        timeStyle = NSDateFormatterNoStyle
    }
    return formatter.stringFromDate(date)
}

internal actual fun formatShortDate(date: LocalDate, localeTag: String): String =
    formatLocalDateTemplate(date, localeTag, "dMMM")

internal actual fun formatWeekdayShortDate(date: LocalDate, localeTag: String): String =
    formatLocalDateTemplate(date, localeTag, "EEEdMMM")

internal actual fun formatShortTime(instant: Instant, localeTag: String): String {
    val date = NSDate.dateWithTimeIntervalSince1970(instant.toEpochMilliseconds().toDouble() / MillisPerSecond)
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
        dateStyle = NSDateFormatterNoStyle
        timeStyle = NSDateFormatterShortStyle
    }
    return formatter.stringFromDate(date)
}

internal actual fun languageName(code: String, localeTag: String): String {
    if (code.isBlank()) return code
    val locale = NSLocale.localeWithLocaleIdentifier(localeTag)
    val languagePart = code.substringBefore('-')
    val name = locale.localizedStringForLanguageCode(languagePart)
    if (name.isNullOrBlank() || name.equals(languagePart, ignoreCase = true)) return code
    return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}

@Composable
internal actual fun currentLocaleTag(): String = defaultLocaleTag()

@Composable
internal actual fun sizeText(bytes: Long): String =
    NSByteCountFormatter.stringFromByteCount(bytes, countStyle = NSByteCountFormatterCountStyleDecimal)

private fun formatLocalDateTemplate(date: LocalDate, localeTag: String, template: String): String {
    val components = NSDateComponents().apply {
        year = date.year.toLong()
        month = date.month.number.toLong()
        day = date.day.toLong()
        hour = NoonHour
    }
    val nsDate = NSCalendar.currentCalendar.dateFromComponents(components) ?: return date.toString()
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
        setLocalizedDateFormatFromTemplate(template)
    }
    return formatter.stringFromDate(nsDate)
}
