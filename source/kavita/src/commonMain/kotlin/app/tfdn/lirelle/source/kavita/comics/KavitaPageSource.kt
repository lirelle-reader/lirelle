package app.tfdn.lirelle.source.kavita.comics

import app.tfdn.lirelle.core.comics.PageSink
import app.tfdn.lirelle.core.comics.PageSource
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.kavita.library.kavitaFile
import app.tfdn.lirelle.source.kavita.network.KavitaCall
import app.tfdn.lirelle.source.kavita.network.KavitaErrors
import app.tfdn.lirelle.source.kavita.network.KavitaHttpException
import app.tfdn.lirelle.source.kavita.network.copyBlocks
import app.tfdn.lirelle.source.kavita.network.flushOutput
import app.tfdn.lirelle.source.kavita.network.onDevice
import app.tfdn.lirelle.source.kavita.reading.KavitaReadingApi
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import okio.IOException

/**
 * The pages of the comics of a Kavita server (a chapter whose file is an archive or a folder of images). The app and
 * Kavita both count pages from 0, and the page count comes from the chapter's information. Kavita answers a page
 * past the end with the last one, so a negative index is refused here and the end is the count's. The key goes in
 * the address of a page: the profile's client adds it. Its calls block while bytes are read and written: they are
 * made where that is allowed.
 *
 * @param serverUrl the profile's server, without a trailing slash. Read on every call.
 */
internal class KavitaPageSource(
    private val api: KavitaReadingApi,
    private val errors: KavitaErrors,
    private val serverUrl: () -> String,
) : PageSource {

    override fun servesByPages(kind: PagedKind): Boolean = kind == PagedKind.Comic

    override suspend fun pageCount(kind: PagedKind, fileId: FileId): ApiResult<Int> {
        val chapterId = chapterOf(kind, fileId) ?: return ApiResult.Failure(ApiError.NotFound)
        return errors.call(KavitaCall.Authenticated) { api.chapterInfo(serverUrl(), chapterId).pages }
    }

    override suspend fun page(kind: PagedKind, fileId: FileId, index: Int, sink: PageSink): ApiResult<Unit> {
        val chapterId = chapterOf(kind, fileId)
        if (chapterId == null || index < 0) return ApiResult.Failure(ApiError.NotFound)
        // A failure of the sink is a RuntimeException of its own: the errors take it for an unexpected one.
        return errors.call(KavitaCall.Authenticated) {
            api.streamPage(serverUrl(), chapterId, index) { response ->
                response.writeTo(sink)
            }
        }
    }

    /** The page as Kavita has it, without the key: the profile's client adds it. */
    override fun pageUrl(kind: PagedKind, fileId: FileId, index: Int): String? {
        val chapterId = chapterOf(kind, fileId) ?: return null
        return URLBuilder(serverUrl()).apply {
            appendPathSegments(listOf("api", "Reader", "image"), encodeSlash = true)
            parameters.append("chapterId", chapterId.toString())
            parameters.append("page", index.toString())
        }.buildString()
    }

    /** The chapter a file of a kind read by pages belongs to; null for another kind, or an id that is not Kavita's. */
    private fun chapterOf(kind: PagedKind, fileId: FileId): Int? =
        if (servesByPages(kind)) fileId.kavitaFile()?.chapterId else null
}

/** A block at a time: a page is never held whole in memory, and a cancelled fetch stops between two blocks. */
private suspend fun HttpResponse.writeTo(sink: PageSink) {
    if (!status.isSuccess()) throw KavitaHttpException(status.value)
    val channel = bodyAsChannel()
    val out = onDevice { sink.open() }
    var completed = false
    try {
        copyBlocks(channel, out)
        onDevice { out.flushOutput() }
        completed = true
    } finally {
        if (completed) {
            onDevice { out.close() }
        } else {
            try {
                out.close()
            } catch (_: IOException) {
                // The copy's failure is the one told.
            }
        }
    }
}
