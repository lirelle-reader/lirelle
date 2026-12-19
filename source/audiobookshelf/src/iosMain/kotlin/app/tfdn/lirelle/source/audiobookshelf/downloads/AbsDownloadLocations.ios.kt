package app.tfdn.lirelle.source.audiobookshelf.downloads

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.source.audiobookshelf.library.absId
import app.tfdn.lirelle.source.audiobookshelf.library.absItemFile
import app.tfdn.lirelle.source.audiobookshelf.library.absUuid
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.parseUrl

/** iOS [DownloadLocations] for Audiobookshelf (audio assets and primary ebook files). */
internal class AbsDownloadLocations(private val serverUrl: () -> String?) : DownloadLocations {

    override fun url(bookId: BookId, source: FileSource): String? {
        val itemId = bookId.absId ?: return null
        return when (source) {
            is FileSource.Whole ->
                source.fileId.absItemFile()?.takeIf { it.itemId == itemId }?.let { fileDownload(itemId, it.ino) }
            is FileSource.AudioAsset -> source.assetId.absUuid()?.let { ino -> fileDownload(itemId, ino) }
            is FileSource.Page, is FileSource.Audioless, is FileSource.ReadAlongTrack -> null
        }
    }

    private fun fileDownload(itemId: String, ino: String): String? {
        val base = serverUrl()?.let(::parseUrl) ?: return null
        return URLBuilder(base).apply {
            appendPathSegments(listOf("api", "items", itemId, "file", ino, "download"), encodeSlash = true)
        }.buildString()
    }
}
