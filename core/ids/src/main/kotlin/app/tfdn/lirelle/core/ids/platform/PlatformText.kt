package app.tfdn.lirelle.core.ids.platform

import java.text.Collator
import java.text.Normalizer
import java.text.NumberFormat
import java.util.Locale

private val CombiningMarks = Regex("""\p{Mn}+""")

/**
 * Returns a locale-aware string comparator using the device's default locale (primary strength, ignoring case and
 * accents when sorting titles/authors/genres). Isolated here so Phase 2 KMP can provide an iOS `actual`.
 */
fun localeCollator(): Comparator<String> {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    return Comparator { a, b -> collator.compare(a, b) }
}

/**
 * Returns a locale-aware string comparator with the default collator strength.
 */
fun defaultLocaleCollator(): Comparator<String> {
    val collator = Collator.getInstance()
    return Comparator { a, b -> collator.compare(a, b) }
}

/** Returns the device's default locale as a BCP-47 language tag (e.g. `"fr-FR"` or `"en-US"`). */
fun defaultLocaleTag(): String = Locale.getDefault().toLanguageTag()

/** Strips diacritical marks from [text] (e.g. `"Été"` -> `"Ete"`). */
fun stripDiacritics(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(CombiningMarks, "")

/**
 * Formats [value] with up to [maxFractionDigits] fractional digits using the BCP-47 [localeTag]
 * (or the default locale when null).
 */
fun formatDecimal(value: Double, maxFractionDigits: Int = 1, localeTag: String? = null): String {
    val locale = localeTag?.let(Locale::forLanguageTag) ?: Locale.getDefault()
    return NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = maxFractionDigits
        minimumFractionDigits = 0
    }.format(value)
}
