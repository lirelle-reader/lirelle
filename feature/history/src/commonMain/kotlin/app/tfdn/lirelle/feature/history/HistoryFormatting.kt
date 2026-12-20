package app.tfdn.lirelle.feature.history

import androidx.compose.runtime.Composable
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

@Composable
internal expect fun currentLocaleTag(): String

internal expect fun formatMonthYear(month: YearMonth, localeTag: String): String

internal expect fun formatMediumDate(date: LocalDate, localeTag: String): String

internal expect fun formatLongDate(date: LocalDate, localeTag: String): String

internal expect fun formatMediumInstant(instant: Instant): String

internal expect fun formatIntegerCount(value: Int): String

internal expect fun formatOneDecimal(value: Double, localeTag: String): String

internal expect fun formatMonthShort(monthNumber: Int, localeTag: String): String

internal expect fun formatMonthFullStandalone(monthNumber: Int, localeTag: String): String

internal expect fun formatMonthNarrowStandalone(monthNumber: Int, localeTag: String): String
