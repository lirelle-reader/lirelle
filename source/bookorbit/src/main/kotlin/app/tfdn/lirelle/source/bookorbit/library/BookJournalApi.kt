package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.BookJournalEntryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.CreateBookJournalEntryRequest
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.ensureSuccess
import app.tfdn.lirelle.source.bookorbit.network.optionalParameter
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

/** BookOrbit per-book reading journal routes. Paths are relative to `<server>/api/v1/`. */
internal class BookJournalApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun list(bookId: Long, status: String? = null): List<BookJournalEntryDto> =
        client.get(bookOrbitUrl(serverUrl, "books", bookId.toString(), "journal")) {
            optionalParameter("status", status)
        }.bodyOrThrow()

    suspend fun create(bookId: Long, body: CreateBookJournalEntryRequest): BookJournalEntryDto =
        client.post(bookOrbitUrl(serverUrl, "books", bookId.toString(), "journal")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    suspend fun update(bookId: Long, clientId: String, body: JsonObject): BookJournalEntryDto =
        client.patch(bookOrbitUrl(serverUrl, "books", bookId.toString(), "journal", clientId)) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    suspend fun trash(bookId: Long, clientId: String) {
        client.delete(bookOrbitUrl(serverUrl, "books", bookId.toString(), "journal", clientId)).ensureSuccess()
    }

    suspend fun restore(bookId: Long, clientId: String): BookJournalEntryDto =
        client.post(bookOrbitUrl(serverUrl, "books", bookId.toString(), "journal", clientId, "restore")).bodyOrThrow()

    suspend fun purge(bookId: Long, clientId: String) {
        client.delete(bookOrbitUrl(serverUrl, "books", bookId.toString(), "journal", clientId, "permanent"))
            .ensureSuccess()
    }
}
