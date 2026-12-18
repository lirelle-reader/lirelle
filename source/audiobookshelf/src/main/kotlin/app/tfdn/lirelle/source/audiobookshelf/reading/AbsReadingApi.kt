package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.source.audiobookshelf.network.absUrl
import app.tfdn.lirelle.source.audiobookshelf.network.ensureSuccess
import app.tfdn.lirelle.source.audiobookshelf.reading.dto.AbsEbookWriteDto
import io.ktor.client.HttpClient
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

/**
 * Audiobookshelf's routes for reading an ebook, relative to the server's address. The progress record is read with
 * [app.tfdn.lirelle.source.audiobookshelf.listening.AbsListeningApi.progress]; the ebook's file is fetched with
 * [AbsEbookFileApi], on a client of its own. Every one exists from 2.26.
 */
internal interface AbsReadingApi {

    /** Writes the ebook's fields sent and no other: the last write wins whatever its date. Answers `OK`. */
    suspend fun saveEbookProgress(itemId: String, write: AbsEbookWriteDto)
}

internal class KtorAbsReadingApi(
    private val client: HttpClient,
    private val serverUrl: String,
) : AbsReadingApi {

    override suspend fun saveEbookProgress(itemId: String, write: AbsEbookWriteDto) {
        client.patch(absUrl(serverUrl, "api", "me", "progress", itemId)) {
            contentType(ContentType.Application.Json)
            setBody(write)
        }.ensureSuccess()
    }
}
