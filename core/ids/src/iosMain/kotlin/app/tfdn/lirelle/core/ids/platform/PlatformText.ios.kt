@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.ids.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCaseInsensitiveSearch
import platform.Foundation.NSDiacriticInsensitiveSearch
import platform.Foundation.NSLocale
import platform.Foundation.NSMakeRange
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSString
import platform.Foundation.compare
import platform.Foundation.currentLocale
import platform.Foundation.localeIdentifier
import platform.Foundation.localizedCompare
import platform.Foundation.stringByFoldingWithOptions

@Suppress("CAST_NEVER_SUCCEEDS")
private fun String.asNsString(): NSString = this as NSString

actual fun localeCollator(): Comparator<String> {
    val locale = NSLocale.currentLocale
    val options = NSCaseInsensitiveSearch or NSDiacriticInsensitiveSearch
    return Comparator { a, b ->
        val nsA = a.asNsString()
        nsA.compare(b, options = options, range = NSMakeRange(0u, nsA.length), locale = locale).toInt()
    }
}

actual fun defaultLocaleCollator(): Comparator<String> = Comparator { a, b ->
    a.asNsString().localizedCompare(b).toInt()
}

actual fun defaultLocaleTag(): String =
    NSLocale.currentLocale.localeIdentifier.substringBefore('@').replace('_', '-')

actual fun stripDiacritics(text: String): String =
    text.asNsString().stringByFoldingWithOptions(NSDiacriticInsensitiveSearch, locale = null)

actual fun formatDecimal(value: Double, maxFractionDigits: Int, localeTag: String?): String {
    val formatter = NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = localeTag?.let { NSLocale(localeIdentifier = it) } ?: NSLocale.currentLocale
        maximumFractionDigits = maxFractionDigits.toULong()
        minimumFractionDigits = 0u
    }
    return formatter.stringFromNumber(NSNumber(double = value)) ?: value.toString()
}
