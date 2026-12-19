package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.date_today
import app.tfdn.lirelle.core.ui.resources.date_yesterday
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone

private const val MillisPerSecond = 1000.0

@Composable
actual fun dayLabel(at: Instant, now: Instant): String {
    val words = DayWords(
        today = stringResource(Res.string.date_today),
        yesterday = stringResource(Res.string.date_yesterday),
    )
    return formatDayLabel(at, now, words)
}

internal fun formatDayLabel(
    at: Instant,
    now: Instant,
    words: DayWords,
    locale: NSLocale = NSLocale.currentLocale,
    timeZone: NSTimeZone = NSTimeZone.localTimeZone,
): String {
    val atDate = NSDate.dateWithTimeIntervalSince1970(at.toEpochMilliseconds().toDouble() / MillisPerSecond)
    val nowDate = NSDate.dateWithTimeIntervalSince1970(now.toEpochMilliseconds().toDouble() / MillisPerSecond)
    val calendar = NSCalendar.currentCalendar.copy() as NSCalendar
    calendar.timeZone = timeZone
    val startAt = calendar.startOfDayForDate(atDate)
    val startNow = calendar.startOfDayForDate(nowDate)
    val days = calendar.components(NSCalendarUnitDay, fromDate = startAt, toDate = startNow, options = 0u).day
    return when (days) {
        0L -> words.today
        1L -> words.yesterday
        else -> {
            val sameYear = calendar.component(NSCalendarUnitYear, fromDate = atDate) ==
                calendar.component(NSCalendarUnitYear, fromDate = nowDate)
            val formatter = NSDateFormatter().apply {
                this.locale = locale
                this.timeZone = timeZone
                setLocalizedDateFormatFromTemplate(if (sameYear) "MMMd" else "yMMMd")
            }
            formatter.stringFromDate(atDate).replace(' ', NoBreakSpace)
        }
    }
}
