package app.tfdn.lirelle.feature.book

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.tfdn.lirelle.core.library.model.formatRating
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate

internal actual fun dateText(instant: Instant, localeTag: String): String =
    dateText(instant, Locale.forLanguageTag(localeTag))

internal fun dateText(instant: Instant, locale: Locale, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(locale)
        .format(instant.toJavaInstant().atZone(zone).toLocalDate())

internal actual fun formatShortDate(date: LocalDate, localeTag: String): String =
    date.toJavaLocalDate().format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag(localeTag)))

internal actual fun formatWeekdayShortDate(date: LocalDate, localeTag: String): String =
    date.toJavaLocalDate().format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag(localeTag)))

internal actual fun formatShortTime(instant: Instant, localeTag: String): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(Locale.forLanguageTag(localeTag))
        .format(instant.toJavaInstant().atZone(ZoneId.systemDefault()))

internal actual fun languageName(code: String, localeTag: String): String =
    languageName(code, Locale.forLanguageTag(localeTag))

internal fun languageName(code: String, locale: Locale): String {
    val name = Locale.forLanguageTag(code).getDisplayLanguage(locale)
    // An unknown code comes back unchanged (or empty for a malformed tag).
    if (name.isBlank() || name.equals(code.substringBefore('-'), ignoreCase = true)) return code
    return name.replaceFirstChar { it.titlecase(locale) }
}

internal fun ratingText(rating: Float, locale: Locale): String = formatRating(rating, locale.toLanguageTag())

@Composable
internal actual fun currentLocaleTag(): String = LocalConfiguration.current.locales[0].toLanguageTag()

@Composable
internal actual fun sizeText(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
