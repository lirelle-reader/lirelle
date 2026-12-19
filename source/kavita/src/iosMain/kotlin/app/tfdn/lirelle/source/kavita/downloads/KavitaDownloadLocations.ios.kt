package app.tfdn.lirelle.source.kavita.downloads

import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.source.kavita.library.kavitaFile
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.parseUrl

/** iOS [DownloadLocations] for Kavita (comic pages and chapter whole-file downloads). */
internal class KavitaDownloadLocations(
    private val pages: PageSource,
    private val serverUrl: () -> String?,
) : DownloadLocations {
    override fun url(bookId: BookId, source: FileSource): String? = when (source) {
        is FileSource.Page -> pages.pageUrl(source.kind, source.fileId, source.index)
        is FileSource.Whole -> source.fileId.kavitaFile()?.let { chapterDownload(it.chapterId) }
        is FileSource.Audioless, is FileSource.AudioAsset, is FileSource.ReadAlongTrack -> null
    }

    private fun chapterDownload(chapterId: Int): String? {
        val base = serverUrl()?.let(::parseUrl) ?: return null
        return URLBuilder(base).apply {
            appendPathSegments(listOf("api", "Download", "chapter"), encodeSlash = true)
            parameters.append("chapterId", chapterId.toString())
        }.buildString()
    }
}
