package app.tfdn.lirelle.core.network

import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl

/** Result of normalising what the user typed as the server address. */
sealed interface ServerAddress {

    /** [url] has a scheme and no trailing slash. [isCleartext] is true for `http`. */
    data class Valid(val url: String, val isCleartext: Boolean) : ServerAddress

    data object Invalid : ServerAddress

    companion object {
        private val Scheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

        fun parse(input: String): ServerAddress {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return Invalid
            // Only a scheme at the very start counts: `host/path?next=http://x` has none.
            val withScheme = if (Scheme.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
            val parsed = parseUrl(withScheme) ?: return Invalid
            val isHttp = parsed.protocol == URLProtocol.HTTP
            val validScheme = isHttp || parsed.protocol == URLProtocol.HTTPS
            val hasCredentials = parsed.user != null || parsed.password != null
            if (!validScheme || parsed.host.isBlank() || hasCredentials) return Invalid
            val normalised = URLBuilder(parsed).apply {
                encodedParameters.clear()
                fragment = ""
            }.buildString().trimEnd('/')
            return Valid(normalised, isCleartext = isHttp)
        }
    }
}
