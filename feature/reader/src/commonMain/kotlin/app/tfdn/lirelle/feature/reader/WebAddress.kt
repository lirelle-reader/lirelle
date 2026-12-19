package app.tfdn.lirelle.feature.reader

import io.ktor.http.parseUrl

private val WebSchemes = setOf("http", "https")

/**
 * [href] when it is a web address a browser may be given, null otherwise. A link of a book can
 * be anything (`javascript:`, `intent:`, `file:`, `content:`...): only a well-formed `http` or
 * `https` address with a host goes through.
 */
private const val MinPrintableAscii = 0x20

internal fun webAddress(href: String): String? {
    val hasWebScheme = href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)
    val afterScheme = href.substringAfter("://", missingDelimiterValue = "")
    val validPrefix = hasWebScheme &&
        afterScheme.isNotEmpty() &&
        !afterScheme.startsWith('/') &&
        href.none { it.isWhitespace() || it.code < MinPrintableAscii }
    val url = if (validPrefix) parseUrl(href) else null
    val web = url != null &&
        url.protocol.name.lowercase() in WebSchemes &&
        url.host.isNotEmpty() &&
        url.encodedUser == null &&
        url.encodedPassword == null
    return if (web) href else null
}
