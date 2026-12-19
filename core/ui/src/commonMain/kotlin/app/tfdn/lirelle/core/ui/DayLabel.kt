package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import kotlin.time.Instant

internal const val NoBreakSpace = '\u00A0'

/** The words for the two days that are not told by their date. */
data class DayWords(val today: String, val yesterday: String)

/**
 * "today", "yesterday", then the date ("Nov 2", with the year when it is not this one): the day of
 * a moment as seen from another, in the device's language and time zone. Lower case, to follow a
 * separator in a line of details. The parts of a date are not parted at the end of a line.
 */
@Composable
expect fun dayLabel(at: Instant, now: Instant): String
