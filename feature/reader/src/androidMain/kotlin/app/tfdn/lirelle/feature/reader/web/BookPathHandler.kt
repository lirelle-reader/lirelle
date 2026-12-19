package app.tfdn.lirelle.feature.reader.web

import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import app.tfdn.lirelle.core.reader.archive.EpubArchive
import app.tfdn.lirelle.feature.reader.BookContent
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.io.IOException
import okio.Path

/**
 * Serves the current book: `<token>/index.json` and `<token>/<entry>` of an EPUB, `<token>/file` of a book that
 * is one file. The path arrives decoded, and the rest of it after the token is taken as the exact name of an
 * entry: the archive only opens what it lists. The one file is read from the disk as the web view takes it: it
 * is never held whole here.
 */
internal class BookPathHandler(private val books: BookServer) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): WebResourceResponse {
        val book = books.current()
        val token = path.substringBefore('/')
        val entry = path.substringAfter('/', missingDelimiterValue = "")
        if (book == null || !books.matches(token, book)) return notFound()
        return when (val content = book.content) {
            is BookContent.Epub -> entryOf(content.archive, book.index, entry)
            is BookContent.Whole -> if (entry == BookWholeName) whole(content.file) else notFound()
        }
    }

    private fun entryOf(archive: EpubArchive, index: ByteArray?, entry: String): WebResourceResponse = when {
        entry == BookIndexName && index != null -> served(JsonMediaType, Utf8, ByteArrayInputStream(index))
        else -> archive.open(entry)?.let { served(archive.mediaType(entry), null, it) } ?: notFound()
    }

    /** A file that has gone from the cache is not found: the page then says it could not open the book. */
    private fun whole(file: Path): WebResourceResponse = try {
        served(BinaryMediaType, null, FileInputStream(file.toFile()))
    } catch (_: IOException) {
        notFound()
    }
}
