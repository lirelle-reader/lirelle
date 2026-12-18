package app.tfdn.lirelle.source.komga.library

import app.tfdn.lirelle.source.komga.network.bodyOrThrow
import app.tfdn.lirelle.source.komga.network.dto.BookDto
import app.tfdn.lirelle.source.komga.network.dto.LibraryDto
import app.tfdn.lirelle.source.komga.network.dto.PageDto
import app.tfdn.lirelle.source.komga.network.dto.ReadListDto
import app.tfdn.lirelle.source.komga.network.dto.SeriesDto
import app.tfdn.lirelle.source.komga.network.komgaUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

/**
 * What a Komga profile asks of its server about its library, with its key (the authenticated client's). Lists are
 * Spring pages: `page` from 0, `size`, and `sort` as `property,asc|desc`, one per key. The list routes take a search
 * ([bookSearch], [readListBookSearch], [seriesSearch]) in their body.
 */
class KomgaLibraryApi(private val client: HttpClient) {

    internal suspend fun books(
        serverUrl: String,
        search: JsonObject,
        page: Int,
        size: Int,
        sort: List<String>,
    ): PageDto<BookDto> = client.post(komgaUrl(serverUrl, "api", "v1", "books", "list")) {
        parameter("page", page)
        parameter("size", size)
        sort.forEach { parameter("sort", it) }
        contentType(ContentType.Application.Json)
        setBody(search)
    }.bodyOrThrow()

    internal suspend fun series(
        serverUrl: String,
        search: JsonObject,
        page: Int,
        size: Int,
        sort: List<String>,
    ): PageDto<SeriesDto> = client.post(komgaUrl(serverUrl, "api", "v1", "series", "list")) {
        parameter("page", page)
        parameter("size", size)
        sort.forEach { parameter("sort", it) }
        contentType(ContentType.Application.Json)
        setBody(search)
    }.bodyOrThrow()

    /** The libraries the account can open, in Komga's order (a bare array). */
    internal suspend fun libraries(serverUrl: String): List<LibraryDto> =
        client.get(komgaUrl(serverUrl, "api", "v1", "libraries")).bodyOrThrow()

    internal suspend fun book(serverUrl: String, bookId: String): BookDto =
        client.get(komgaUrl(serverUrl, "api", "v1", "books", bookId)).bodyOrThrow()

    internal suspend fun oneSeries(serverUrl: String, seriesId: String): SeriesDto =
        client.get(komgaUrl(serverUrl, "api", "v1", "series", seriesId)).bodyOrThrow()

    internal suspend fun readLists(serverUrl: String, page: Int, size: Int): PageDto<ReadListDto> =
        client.get(komgaUrl(serverUrl, "api", "v1", "readlists")) {
            parameter("page", page)
            parameter("size", size)
        }.bodyOrThrow()

    /** The next book of each series the account reads ("on deck"), in Komga's order. */
    internal suspend fun onDeck(serverUrl: String, page: Int, size: Int): PageDto<BookDto> =
        client.get(komgaUrl(serverUrl, "api", "v1", "books", "ondeck")) {
            parameter("page", page)
            parameter("size", size)
        }.bodyOrThrow()

    /** The genres' names, every one at once: Komga does not count their books. */
    internal suspend fun genres(serverUrl: String, unpaged: Boolean = true): PageDto<String> =
        client.get(komgaUrl(serverUrl, "api", "v2", "genres")) {
            parameter("unpaged", unpaged)
        }.bodyOrThrow()

    /**
     * The genres' names as a plain list, the route of the Komgas before 1.26 (which have no [genres]); deprecated,
     * kept until Komga 2.0.
     */
    suspend fun genresV1(serverUrl: String): List<String> =
        client.get(komgaUrl(serverUrl, "api", "v1", "genres")).bodyOrThrow()
}
