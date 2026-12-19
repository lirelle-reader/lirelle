package app.tfdn.lirelle.feature.reader.web

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.tfdn.lirelle.core.reader.archive.EpubArchive
import app.tfdn.lirelle.feature.reader.BookContent
import app.tfdn.lirelle.feature.reader.bridge.ReaderEngine
import app.tfdn.lirelle.feature.reader.constantTimeEquals
import app.tfdn.lirelle.feature.reader.secureRandomHex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

const val MinimumWebViewMajorVersion = 120

internal const val BookPrefix = "/book/"
internal const val BookIndexName = "index.json"
internal const val BookWholeName = "file"
private const val TokenBytes = 32

/**
 * Sent with every response of the origin; the page repeats it in a `<meta>`. Without `blob:` or `'unsafe-inline'`
 * for scripts, nothing a book contains can run, in the page or in the frames that show the book.
 */
internal const val ContentSecurityPolicy = "default-src 'none'; script-src 'self'; " +
    "style-src 'self' blob: 'unsafe-inline'; img-src 'self' blob: data:; font-src 'self' blob: data:; " +
    "media-src blob:; connect-src 'self'; frame-src blob:; object-src 'none'; base-uri 'none'; form-action 'none'"

internal const val Utf8 = "utf-8"
internal const val JsonMediaType = "application/json"
internal const val BinaryMediaType = "application/octet-stream"

private val AssetMediaTypes = mapOf(
    "html" to "text/html",
    "js" to "text/javascript",
    "css" to "text/css",
    "json" to JsonMediaType,
    "woff2" to "font/woff2",
)

internal val TextMediaTypes = setOf("text/html", "text/javascript", "text/css", JsonMediaType)

internal val SecurityHeaders = mapOf(
    "Content-Security-Policy" to ContentSecurityPolicy,
    "X-Content-Type-Options" to "nosniff",
    "Cache-Control" to "no-store",
)

internal fun assetMediaType(path: String): String {
    val extension = path.substringAfterLast('/').substringAfterLast('.', missingDelimiterValue = "")
    return AssetMediaTypes[extension.lowercase()] ?: BinaryMediaType
}

/** A relative path made of real names only: no `..`, no `.`, no empty segment, no backslash. */
internal fun isPlainPath(path: String): Boolean =
    '\\' !in path && path.split('/').none { it.isEmpty() || it == "." || it == ".." }

/** A book and the token it is served under. */
internal class ServedBook(val token: String, val content: BookContent) {
    val base: String = "$BookPrefix$token/"

    /** `{"entries": {"<path>": <uncompressed size>}}` of an EPUB; null for a book that is one file. */
    val index: ByteArray? by lazy { (content as? BookContent.Epub)?.archive?.let(::indexOf) }
}

private fun indexOf(archive: EpubArchive): ByteArray = buildJsonObject {
    putJsonObject("entries") { archive.entries.forEach { (path, size) -> put(path, JsonPrimitive(size)) } }
}.toString().encodeToByteArray()

/** The one book the web view may read at a time. The web view asks from its own threads. */
internal class BookServer {
    private val served = MutableStateFlow<ServedBook?>(null)
    private val address = MutableStateFlow<String?>(null)

    /** `/book/<token>/` of the book being served. */
    val base: StateFlow<String?> = address.asStateFlow()

    fun current(): ServedBook? = served.value

    /** Serves [content] under a new token, or nothing. What was served before is gone at once; it is not closed. */
    fun serve(content: BookContent?) {
        val book = content?.let { ServedBook(secureRandomHex(TokenBytes), it) }
        served.value = book
        address.value = book?.base
    }

    fun matches(token: String, book: ServedBook): Boolean = constantTimeEquals(token, book.token)
}

/**
 * The web view that shows the reader page. It is created once, loads the page from the app's own origin, and is
 * destroyed when it leaves the composition.
 */
@Composable
expect fun ReaderWebView(
    book: BookContent?,
    onEngine: (ReaderEngine) -> Unit,
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.background,
)
