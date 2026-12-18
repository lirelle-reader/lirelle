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
        private val ExplicitZeroPort = Regex("^[A-Za-z][A-Za-z0-9+.-]*://[^/?#]*:0+(?:[/?#]|$)")
        private val ValidIpv6Bracketed = Regex("^\\[[0-9a-fA-F:]+\\]$")

        fun parse(input: String): ServerAddress {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return Invalid
            // Only a scheme at the very start counts: `host/path?next=http://x` has none.
            val withScheme = if (Scheme.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
            val parsed = if (ExplicitZeroPort.containsMatchIn(withScheme)) null else parseUrl(withScheme)
            if (parsed == null) return Invalid
            val isHttp = parsed.protocol == URLProtocol.HTTP
            val validScheme = isHttp || parsed.protocol == URLProtocol.HTTPS
            val validHost = parsed.host.isNotBlank() && isValidBracketedHost(parsed.host)
            val hasCredentials = parsed.user != null || parsed.password != null
            if (!validScheme || !validHost || hasCredentials) return Invalid
            val normalised = URLBuilder(parsed).apply {
                host = parsed.host.lowercase()
                encodedParameters.clear()
                trailingQuery = false
                fragment = ""
            }.buildString().trimEnd('/')
            return Valid(normalised, isCleartext = isHttp)
        }

        private fun isValidBracketedHost(host: String): Boolean {
            if (!host.startsWith('[') && !host.endsWith(']')) return true
            return ValidIpv6Bracketed.matches(host) && ':' in host
        }
    }
}
