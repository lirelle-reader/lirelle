package app.tfdn.lirelle.source.komga.comics

import app.tfdn.lirelle.source.komga.network.bodyOrThrow
import app.tfdn.lirelle.source.komga.network.komgaUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import kotlinx.serialization.Serializable

/** What Komga asks to convert a page to, for a format the device cannot draw. */
internal const val JpegConversion = "jpeg"

/**
 * The pages of a Komga book, relative to the server's address: listed with their formats, and served one at a time.
 * Komga numbers them from 1; it answers 404 for a book whose media is not ready, and refuses (403) the page itself to
 * an account without the page streaming role.
 */
internal class KomgaPagesApi(private val client: HttpClient) {

    suspend fun pages(serverUrl: String, bookId: String): List<BookPageDto> =
        client.get(komgaUrl(serverUrl, "api", "v1", "books", bookId, "pages")).bodyOrThrow()

    /**
     * Streams the picture as Komga has it, or converted to [convert] when given, so bytes are never buffered whole in
     * memory and coroutine cancellation aborts the transfer immediately.
     */
    suspend fun streamPage(
        serverUrl: String,
        bookId: String,
        number: Int,
        convert: String?,
        block: suspend (HttpResponse) -> Unit,
    ) {
        client.prepareGet(komgaUrl(serverUrl, "api", "v1", "books", bookId, "pages", number.toString())) {
            convert?.let { parameter("convert", it) }
        }.execute(block)
    }
}

/** One page of a book (`PageDto`): its number from 1 and its format; its size and name are not read. */
@Serializable
internal data class BookPageDto(val number: Int = 0, val mediaType: String = "")
