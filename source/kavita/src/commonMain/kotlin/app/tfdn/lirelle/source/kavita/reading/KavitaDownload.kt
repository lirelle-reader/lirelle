package app.tfdn.lirelle.source.kavita.reading

import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.kavita.library.KavitaFileRef
import app.tfdn.lirelle.source.kavita.network.KavitaCall
import app.tfdn.lirelle.source.kavita.network.KavitaErrors
import app.tfdn.lirelle.source.kavita.network.KavitaHttpException
import app.tfdn.lirelle.source.kavita.network.copyBlocks
import app.tfdn.lirelle.source.kavita.network.onDevice
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import okio.BufferedSink

private val ZipTypes = setOf("zip", "x-zip-compressed")

/**
 * The files Kavita serves whole, into the reader cache's sink: an EPUB from `Download/chapter` (the first EPUB of a
 * zip when the chapter has several files, which needs the account's right to download), a PDF from `Reader/pdf`.
 * A comic is served by pages, not as a file.
 */
internal class KavitaDownload(private val server: KavitaReadingServer, private val errors: KavitaErrors) {

    suspend fun fetch(
        ref: KavitaFileRef,
        sink: BufferedSink,
        onProgress: (DownloadProgress) -> Unit,
    ): ApiResult<Unit> = errors.call(KavitaCall.Authenticated) {
        when (server.chapter(ref).format) {
            "EPUB" -> server.api().streamDownload(server.url, ref.chapterId) { response ->
                if (!response.status.isSuccess()) throw KavitaHttpException(response.status.value)
                copyFile(response, isZip(response.contentType()), sink, onProgress)
            }
            "PDF" -> server.api().streamPdf(server.url, ref.chapterId) { response ->
                if (!response.status.isSuccess()) throw KavitaHttpException(response.status.value)
                copyFile(response, zip = false, sink, onProgress)
            }
            else -> throw ApiErrorException(ApiError.NotFound)
        }
    }
}

/** Kavita answers a chapter of several files as a zip of them. */
internal fun isZip(contentType: ContentType?): Boolean = contentType?.contentSubtype?.lowercase() in ZipTypes

/**
 * The file in [response], into [sink], a block at a time: the body itself, or, for a [zip] of a chapter's files,
 * its first EPUB, the one Kavita's reader reads. [onProgress] counts the bytes of the body as they come. The sink is
 * neither closed nor cleaned up.
 */
internal suspend fun copyFile(
    response: HttpResponse,
    zip: Boolean,
    sink: BufferedSink,
    onProgress: (DownloadProgress) -> Unit,
) {
    val total = response.contentLength()?.takeIf { it >= 0 }
    var read = 0L
    onProgress(DownloadProgress(read, total))
    if (zip) {
        copyZipFirstEpub(response, total, sink, onProgress)
    } else {
        copyBlocks(response.bodyAsChannel(), sink) { bytes ->
            read += bytes
            onProgress(DownloadProgress(read, total))
        }
    }
    onDevice { sink.flush() }
}
