package app.tfdn.lirelle.source.komga.reading

import app.tfdn.lirelle.source.komga.network.komgaUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse

/**
 * A Komga book's whole file, relative to the server's address, on a client with long-transfer patience. Needs the
 * account's `FILE_DOWNLOAD` role; Komga refuses (403) accounts without it.
 */
internal class KomgaFileApi(private val client: HttpClient) {
    suspend fun streamFile(serverUrl: String, bookId: String, block: suspend (HttpResponse) -> Unit) {
        client.prepareGet(komgaUrl(serverUrl, "api", "v1", "books", bookId, "file")).execute(block)
    }
}
