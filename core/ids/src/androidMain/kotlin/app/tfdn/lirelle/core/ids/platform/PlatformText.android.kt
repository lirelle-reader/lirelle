package app.tfdn.lirelle.core.ids.platform

import java.text.Collator
import java.text.Normalizer
import java.text.NumberFormat
import java.util.Locale

private val CombiningMarks = Regex("""\p{Mn}+""")

actual fun localeCollator(): Comparator<String> {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    return Comparator { a, b -> collator.compare(a, b) }
}

actual fun defaultLocaleCollator(): Comparator<String> {
    val collator = Collator.getInstance()
    return Comparator { a, b -> collator.compare(a, b) }
}

actual fun defaultLocaleTag(): String = Locale.getDefault().toLanguageTag()

actual fun stripDiacritics(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(CombiningMarks, "")

actual fun formatDecimal(value: Double, maxFractionDigits: Int, localeTag: String?): String {
    val locale = localeTag?.let(Locale::forLanguageTag) ?: Locale.getDefault()
    return NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = maxFractionDigits
        minimumFractionDigits = 0
    }.format(value)
}
