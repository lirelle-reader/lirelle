package app.tfdn.lirelle.source.komga.downloads

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.source.komga.network.bookFileUrl

/** iOS [DownloadLocations] for Komga (comic pages and EPUB/PDF whole book files). */
internal class KomgaDownloadLocations(
    private val pages: PageSource,
    private val serverUrl: () -> String,
) : DownloadLocations {
    override fun url(bookId: BookId, source: FileSource): String? = when (source) {
        is FileSource.Page -> pages.pageUrl(source.kind, source.fileId, source.index)
        is FileSource.Whole -> bookFileUrl(serverUrl(), source.fileId)
        is FileSource.Audioless, is FileSource.AudioAsset, is FileSource.ReadAlongTrack -> null
    }
}
