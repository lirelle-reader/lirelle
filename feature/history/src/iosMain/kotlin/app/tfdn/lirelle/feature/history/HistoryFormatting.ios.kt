package app.tfdn.lirelle.feature.history

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.ids.platform.defaultLocaleTag
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localeWithLocaleIdentifier

private const val MillisPerSecond = 1000.0
private const val MidMonthDay = 15L
private const val NoonHour = 12L

@Composable
internal actual fun currentLocaleTag(): String = defaultLocaleTag()

private val GregorianCalendar: NSCalendar
    get() = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian)

internal actual fun formatMonthYear(month: YearMonth, localeTag: String): String {
    val components = NSDateComponents().apply {
        year = month.year.toLong()
        this.month = month.month.number.toLong()
        day = MidMonthDay
        hour = NoonHour
    }
    val nsDate = GregorianCalendar.dateFromComponents(components) ?: return month.toString()
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
        dateFormat = "LLLL yyyy"
    }
    return formatter.stringFromDate(nsDate).replaceFirstChar {
        if (it.isLowerCase()) it.titlecase() else it.toString()
    }
}

internal actual fun formatMediumDate(date: LocalDate, localeTag: String): String {
    val components = NSDateComponents().apply {
        year = date.year.toLong()
        month = date.month.number.toLong()
        day = date.day.toLong()
        hour = NoonHour
    }
    val nsDate = GregorianCalendar.dateFromComponents(components) ?: return date.toString()
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
        dateStyle = NSDateFormatterMediumStyle
        timeStyle = NSDateFormatterNoStyle
    }
    return formatter.stringFromDate(nsDate)
}

internal actual fun formatLongDate(date: LocalDate, localeTag: String): String {
    val components = NSDateComponents().apply {
        year = date.year.toLong()
        month = date.month.number.toLong()
        day = date.day.toLong()
        hour = NoonHour
    }
    val nsDate = GregorianCalendar.dateFromComponents(components) ?: return date.toString()
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
        dateStyle = NSDateFormatterLongStyle
        timeStyle = NSDateFormatterNoStyle
    }
    return formatter.stringFromDate(nsDate)
}

internal actual fun formatMediumInstant(instant: Instant): String {
    val date = NSDate.dateWithTimeIntervalSince1970(instant.toEpochMilliseconds().toDouble() / MillisPerSecond)
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.currentLocale
        dateStyle = NSDateFormatterMediumStyle
        timeStyle = NSDateFormatterNoStyle
    }
    return formatter.stringFromDate(date)
}

internal actual fun formatIntegerCount(value: Int): String {
    val formatter = NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = NSLocale.currentLocale
        maximumFractionDigits = 0u
    }
    return formatter.stringFromNumber(NSNumber(int = value)) ?: value.toString()
}

internal actual fun formatOneDecimal(value: Double, localeTag: String): String {
    val formatter = NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
        minimumFractionDigits = 1u
        maximumFractionDigits = 1u
    }
    return formatter.stringFromNumber(NSNumber(double = value)) ?: value.toString()
}

internal actual fun formatMonthShort(monthNumber: Int, localeTag: String): String {
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
    }
    val symbol = formatter.shortMonthSymbols.getOrNull(monthNumber - 1)?.toString()
    return symbol?.trimEnd('.') ?: monthNumber.toString()
}

internal actual fun formatMonthFullStandalone(monthNumber: Int, localeTag: String): String {
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
    }
    return formatter.standaloneMonthSymbols.getOrNull(monthNumber - 1)?.toString() ?: monthNumber.toString()
}

internal actual fun formatMonthNarrowStandalone(monthNumber: Int, localeTag: String): String {
    val formatter = NSDateFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(localeTag)
    }
    return formatter.veryShortStandaloneMonthSymbols.getOrNull(monthNumber - 1)?.toString()
        ?: monthNumber.toString()
}
