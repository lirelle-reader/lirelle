package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.source.audiobookshelf.network.absUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse

/**
 * Audiobookshelf's route of an item's ebook file, relative to the server's address. It goes through a client of its
 * own, the profile's with Audiobookshelf's patience for long transfers: a whole ebook can take longer to come than
 * an ordinary answer is waited for. Exists from 2.26.
 */
internal class AbsEbookFileApi(private val client: HttpClient) {

    /**
     * The item's primary ebook, whole, as it comes: nothing is held in memory. 404 for an item without one, 403 for
     * an item the account may not see; the download right does not guard it.
     */
    suspend fun streamEbook(serverUrl: String, itemId: String, block: suspend (HttpResponse) -> Unit) {
        client.prepareGet(absUrl(serverUrl, "api", "items", itemId, "ebook")).execute(block)
    }
}
