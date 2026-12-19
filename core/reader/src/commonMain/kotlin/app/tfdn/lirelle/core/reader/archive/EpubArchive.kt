package app.tfdn.lirelle.core.reader.archive

import okio.Path

private const val Binary = "application/octet-stream"

private val MediaTypes = mapOf(
    "js" to "text/javascript",
    "mjs" to "text/javascript",
    "css" to "text/css",
    "xhtml" to "application/xhtml+xml",
    "xht" to "application/xhtml+xml",
    "html" to "text/html",
    "htm" to "text/html",
    "svg" to "image/svg+xml",
    "ttf" to "font/ttf",
    "otf" to "font/otf",
    "woff" to "font/woff",
    "woff2" to "font/woff2",
    "jpg" to "image/jpeg",
    "jpeg" to "image/jpeg",
    "png" to "image/png",
    "gif" to "image/gif",
    "webp" to "image/webp",
    "avif" to "image/avif",
    "opf" to "application/oebps-package+xml",
    "ncx" to "application/x-dtbncx+xml",
    "xml" to "application/xml",
)

internal fun epubMediaType(path: String): String {
    val extension = path.substringAfterLast('/').substringAfterLast('.', missingDelimiterValue = "")
    return MediaTypes[extension.lowercase()] ?: Binary
}

/**
 * The entries of a book, served by name. Only what the archive lists under a plain relative name
 * can be opened: nothing here ever resolves a path against the file system.
 */
expect class EpubArchive(file: Path, maxEntryBytes: Long = MaxEntryBytes) : AutoCloseable {
    val entries: Map<String, Long>

    fun readEntry(path: String): ByteArray?

    fun mediaType(path: String): String

    override fun close()
}
