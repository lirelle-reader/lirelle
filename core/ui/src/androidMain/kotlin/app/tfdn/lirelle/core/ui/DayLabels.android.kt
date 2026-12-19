package app.tfdn.lirelle.core.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.date_today
import app.tfdn.lirelle.core.ui.resources.date_yesterday
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import org.jetbrains.compose.resources.stringResource

/**
 * "today", "yesterday", then the date ("Nov 2", with the year when it is not this one): the day of
 * a moment as seen from another, in [zone], in [locale]. Lower case, to follow a separator in a
 * line of details. The parts of a date are not parted at the end of a line.
 */
class DayLabels(private val locale: Locale, private val zone: ZoneId, private val words: DayWords) {
    private val thisYear by lazy(LazyThreadSafetyMode.NONE) { formatter("MMMd") }
    private val otherYear by lazy(LazyThreadSafetyMode.NONE) { formatter("yMMMd") }

    fun of(at: Instant, now: Instant): String {
        val day = at.toJavaInstant().atZone(zone).toLocalDate()
        val current = now.toJavaInstant().atZone(zone).toLocalDate()
        return when (ChronoUnit.DAYS.between(day, current)) {
            0L -> words.today
            1L -> words.yesterday
            else -> day.format(if (day.year == current.year) thisYear else otherYear).replace(' ', NoBreakSpace)
        }
    }

    private fun formatter(skeleton: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
}

/** The [DayLabels] of the app's language and the device's zone, kept while they stay the same. */
@Composable
fun rememberDayLabels(zone: ZoneId = ZoneId.systemDefault()): DayLabels {
    val locale = LocalConfiguration.current.locales[0]
    val words = DayWords(
        today = stringResource(Res.string.date_today),
        yesterday = stringResource(Res.string.date_yesterday),
    )
    return remember(locale, zone, words) { DayLabels(locale, zone, words) }
}

@Composable
actual fun dayLabel(at: Instant, now: Instant): String = dayLabel(at, now, ZoneId.systemDefault())

/** The day of [at] as seen from [now] in [zone]: see [DayLabels]. */
@Composable
fun dayLabel(at: Instant, now: Instant, zone: ZoneId): String = rememberDayLabels(zone).of(at, now)
