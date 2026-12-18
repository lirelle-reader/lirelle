package app.tfdn.lirelle.core.ids.platform

/**
 * Returns a locale-aware string comparator using the device's default locale (primary strength, ignoring case and
 * accents when sorting titles/authors/genres).
 */
expect fun localeCollator(): Comparator<String>

/**
 * Returns a locale-aware string comparator with the default collator strength.
 */
expect fun defaultLocaleCollator(): Comparator<String>

/** Returns the device's default locale as a BCP-47 language tag (e.g. `"fr-FR"` or `"en-US"`). */
expect fun defaultLocaleTag(): String

/** Strips diacritical marks from [text] (e.g. `"Été"` -> `"Ete"`). */
expect fun stripDiacritics(text: String): String

/**
 * Formats [value] with up to [maxFractionDigits] fractional digits using the BCP-47 [localeTag]
 * (or the default locale when null).
 */
expect fun formatDecimal(value: Double, maxFractionDigits: Int = 1, localeTag: String? = null): String
