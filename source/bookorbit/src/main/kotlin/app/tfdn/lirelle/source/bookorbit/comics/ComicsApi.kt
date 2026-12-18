package app.tfdn.lirelle.source.bookorbit.comics

import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import kotlinx.serialization.Serializable

/** The routes of the comics, the same for CBZ, CBR and CB7 files. */
internal const val ComicRoutes = "cbz"

/** The routes of a DjVu, which answer as the comics' do: its pages are pictures the server draws. */
internal const val DjvuRoutes = "djvu"

/**
 * The pages of a book served by pages, relative to `<server>/api/v1/`. The server has the same two routes
 * under [ComicRoutes] and under [DjvuRoutes]: `routes` is one of them.
 */
internal class ComicsApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun pages(routes: String, fileId: Long): PageCountDto =
        client.get(bookOrbitUrl(serverUrl, routes, "files", fileId.toString(), "pages")).bodyOrThrow()

    /**
     * The picture as the server has it; [index] counts from 0, and one past the end answers 404.
     * Streamed through [block] so the page is never held whole in memory and cancellation stops the transfer.
     */
    suspend fun <T> streamPage(
        routes: String,
        fileId: Long,
        index: Int,
        block: suspend (HttpResponse) -> T,
    ): T = client.prepareGet(
        bookOrbitUrl(serverUrl, routes, "files", fileId.toString(), "pages", index.toString()),
    ).execute(block)
}

@Serializable
internal data class PageCountDto(val pageCount: Int)
