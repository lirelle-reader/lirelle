package app.tfdn.lirelle.feature.history

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat
import java.time.Month as JavaMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaYearMonth

@Composable
internal actual fun currentLocaleTag(): String = LocalConfiguration.current.locales[0].toLanguageTag()

internal actual fun formatMonthYear(month: YearMonth, localeTag: String): String {
    val locale = Locale.forLanguageTag(localeTag)
    return month.toJavaYearMonth()
        .format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
        .replaceFirstChar { it.titlecase(locale) }
}

internal actual fun formatMediumDate(date: LocalDate, localeTag: String): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(Locale.forLanguageTag(localeTag))
        .format(date.toJavaLocalDate())

internal actual fun formatLongDate(date: LocalDate, localeTag: String): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
        .withLocale(Locale.forLanguageTag(localeTag))
        .format(date.toJavaLocalDate())

internal actual fun formatMediumInstant(instant: Instant): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(instant.toJavaInstant())

internal actual fun formatIntegerCount(value: Int): String =
    NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)

internal actual fun formatOneDecimal(value: Double, localeTag: String): String =
    String.format(Locale.forLanguageTag(localeTag), "%.1f", value)

internal actual fun formatMonthShort(monthNumber: Int, localeTag: String): String =
    JavaMonth.of(monthNumber).getDisplayName(TextStyle.SHORT, Locale.forLanguageTag(localeTag)).trimEnd('.')

internal actual fun formatMonthFullStandalone(monthNumber: Int, localeTag: String): String =
    JavaMonth.of(monthNumber).getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag(localeTag))

internal actual fun formatMonthNarrowStandalone(monthNumber: Int, localeTag: String): String =
    JavaMonth.of(monthNumber).getDisplayName(TextStyle.NARROW_STANDALONE, Locale.forLanguageTag(localeTag))
