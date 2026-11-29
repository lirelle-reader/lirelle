package app.tfdn.lirelle.source.audiobookshelf.downloads

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.DownloadRefusals
import app.tfdn.lirelle.core.downloads.model.DownloadFailure
import app.tfdn.lirelle.core.downloads.model.FileSource
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.source.audiobookshelf.library.absId
import app.tfdn.lirelle.source.audiobookshelf.library.absItemFile
import app.tfdn.lirelle.source.audiobookshelf.library.absUuid
import app.tfdn.lirelle.source.audiobookshelf.network.AbsCall
import app.tfdn.lirelle.source.audiobookshelf.network.AbsErrors
import java.net.HttpURLConnection
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response

/**
 * Where an Audiobookshelf profile's server serves what is kept of its books: each audio file and the primary ebook
 * through its file download route (`GET api/items/:id/file/:ino/download`), one file at a time — resumable by ranges,
 * without the unresumable whole-item zip, and guarded on the server by the account's download permission.
 * Audiobookshelf serves no comic pages and has no read-along narration; the profile's client adds and renews the
 * bearer token.
 *
 * @param serverUrl the profile's server, read on every call.
 */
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

    private fun fileDownload(itemId: String, ino: String): String? = serverUrl()?.toHttpUrlOrNull()?.newBuilder()
        ?.addPathSegments("api/items")
        ?.addPathSegment(itemId)
        ?.addPathSegment("file")
        ?.addPathSegment(ino)
        ?.addPathSegment("download")
        ?.build()
        ?.toString()
}

/**
 * An Audiobookshelf server's refusal of a kept file, read from its status as its other refusals to the profile's
 * access token. A file refused (403) on the download route is the account's rights: its download permission taken away
 * while it downloads, or access to the item withdrawn, which the download reports as not allowed.
 */
internal class AbsDownloadRefusals(private val errors: AbsErrors = AbsErrors()) : DownloadRefusals {
    override fun refusal(response: Response): ApiError = errors.status(response.code, AbsCall.Authenticated)

    override fun failure(response: Response): DownloadFailure =
        if (response.code == HttpURLConnection.HTTP_FORBIDDEN) DownloadFailure.NotAllowed else super.failure(response)
}
