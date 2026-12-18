package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.BookmarkDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BookmarkWriteDto
import app.tfdn.lirelle.source.bookorbit.library.dto.HighlightDto
import app.tfdn.lirelle.source.bookorbit.library.dto.HighlightWriteDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.ensureSuccess
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

/** The bookmark and annotation routes, relative to `<server>/api/v1/`. None is restricted to the official apps. */
internal class MarksApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    /** A bare array, oldest first. */
    suspend fun bookmarks(bookId: Long, fileId: Long): List<BookmarkDto> =
        client.get(bookOrbitUrl(serverUrl, "books", bookId.toString(), "bookmarks")) {
            parameter("readerFileId", fileId)
        }.bodyOrThrow()

    /** Answers the bookmark already at the same place, if there is one (even a deleted one, revived). */
    suspend fun addBookmark(bookId: Long, bookmark: BookmarkWriteDto): BookmarkDto =
        client.post(bookOrbitUrl(serverUrl, "books", bookId.toString(), "bookmarks")) {
            contentType(ContentType.Application.Json)
            setBody(bookmark)
        }.bodyOrThrow()

    /** Answers 204. */
    suspend fun deleteBookmark(bookId: Long, id: Long) {
        client.delete(bookOrbitUrl(serverUrl, "books", bookId.toString(), "bookmarks", id.toString())).ensureSuccess()
    }

    /** Without `page`: a bare array of all the live highlights of the book. */
    suspend fun highlights(bookId: Long, fileId: Long): List<HighlightDto> =
        client.get(bookOrbitUrl(serverUrl, "books", bookId.toString(), "annotations")) {
            parameter("readerFileId", fileId)
        }.bodyOrThrow()

    suspend fun addHighlight(bookId: Long, highlight: HighlightWriteDto): HighlightDto =
        client.post(bookOrbitUrl(serverUrl, "books", bookId.toString(), "annotations")) {
            contentType(ContentType.Application.Json)
            setBody(highlight)
        }.bodyOrThrow()

    /** [patch] is a JSON object so that `"note": null` can be written. */
    suspend fun changeHighlight(bookId: Long, id: Long, patch: JsonObject): HighlightDto =
        client.patch(bookOrbitUrl(serverUrl, "books", bookId.toString(), "annotations", id.toString())) {
            contentType(ContentType.Application.Json)
            setBody(patch)
        }.bodyOrThrow()

    /** Moves it to the trash. Answers 204. */
    suspend fun deleteHighlight(bookId: Long, id: Long) {
        client.delete(bookOrbitUrl(serverUrl, "books", bookId.toString(), "annotations", id.toString())).ensureSuccess()
    }

    /** Answers 200 with a hub item, which is not read. */
    suspend fun restoreHighlight(id: Long) {
        client.preparePost(bookOrbitUrl(serverUrl, "annotations", id.toString(), "restore")).execute { response ->
            response.ensureSuccess()
        }
    }
}
