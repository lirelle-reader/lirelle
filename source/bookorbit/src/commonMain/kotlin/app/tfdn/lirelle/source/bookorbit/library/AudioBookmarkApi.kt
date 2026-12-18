package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.AudioBookmarkDto
import app.tfdn.lirelle.source.bookorbit.library.dto.AudioBookmarkWriteDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.ensureSuccess
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

/** The audiobook bookmark routes, relative to `<server>/api/v1/`. None is restricted to the official apps. */
internal class AudioBookmarkApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    /** A bare array, in position order. */
    suspend fun list(bookId: Long): List<AudioBookmarkDto> =
        client.get(bookOrbitUrl(serverUrl, "audiobooks", bookId.toString(), "bookmarks")).bodyOrThrow()

    /** An [HttpResponse], because 409 (another bookmark at that second) is an answer, not a failure. */
    suspend fun create(bookId: Long, bookmark: AudioBookmarkWriteDto): HttpResponse =
        client.post(bookOrbitUrl(serverUrl, "audiobooks", bookId.toString(), "bookmarks")) {
            contentType(ContentType.Application.Json)
            setBody(bookmark)
        }

    /** [patch] is a JSON object so that `"note": null` can be written. */
    suspend fun edit(bookId: Long, id: String, patch: JsonObject): AudioBookmarkDto =
        client.patch(bookOrbitUrl(serverUrl, "audiobooks", bookId.toString(), "bookmarks", id)) {
            contentType(ContentType.Application.Json)
            setBody(patch)
        }.bodyOrThrow()

    /** Answers 204. The id stays taken on the server. */
    suspend fun delete(bookId: Long, id: String) {
        client.delete(bookOrbitUrl(serverUrl, "audiobooks", bookId.toString(), "bookmarks", id)).ensureSuccess()
    }
}
