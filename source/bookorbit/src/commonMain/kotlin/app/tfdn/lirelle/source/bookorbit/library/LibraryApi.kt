package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.AuthorSummaryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.AuthorsPageDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BookDetailDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BookSessionsPageDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BooksPageDto
import app.tfdn.lirelle.source.bookorbit.library.dto.CollectionDto
import app.tfdn.lirelle.source.bookorbit.library.dto.GenreDistributionDto
import app.tfdn.lirelle.source.bookorbit.library.dto.LibraryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ReadingProgressListDto
import app.tfdn.lirelle.source.bookorbit.library.dto.RelatedBookDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ScrollerDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SearchDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SeriesBooksPageDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SeriesPageDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SessionsDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SmartScopeDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.optionalParameter
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

/**
 * Library routes, relative to `<server>/api/v1/`. None is restricted to the official apps.
 * Book queries are zero-based pages; `books/{id}/sessions` is one-based.
 */
@Suppress("TooManyFunctions") // One function per server route.
internal class LibraryApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun libraries(): List<LibraryDto> =
        client.get(bookOrbitUrl(serverUrl, "libraries")).bodyOrThrow()

    suspend fun books(query: JsonObject): BooksPageDto =
        client.post(bookOrbitUrl(serverUrl, "books", "query")) {
            contentType(ContentType.Application.Json)
            setBody(query)
        }.bodyOrThrow()

    suspend fun collectionBooks(id: Long, query: JsonObject): BooksPageDto =
        client.post(bookOrbitUrl(serverUrl, "collections", id.toString(), "books", "query")) {
            contentType(ContentType.Application.Json)
            setBody(query)
        }.bodyOrThrow()

    suspend fun smartListBooks(id: Long, query: JsonObject): BooksPageDto =
        client.post(bookOrbitUrl(serverUrl, "smart-scopes", id.toString(), "books", "query")) {
            contentType(ContentType.Application.Json)
            setBody(query)
        }.bodyOrThrow()

    /** [libraryId] narrows the list to one library's series: null sends nothing. */
    suspend fun series(
        page: Int,
        size: Int,
        text: String? = null,
        libraryId: Long? = null,
    ): SeriesPageDto = client.get(bookOrbitUrl(serverUrl, "series")) {
        parameter("page", page)
        parameter("size", size)
        optionalParameter("q", text)
        optionalParameter("libraryId", libraryId)
    }.bodyOrThrow()

    /**
     * [unit] (`volume` or `chapter`) exists since 3.11.0 (`series-units`);
     * older servers refuse it, so null omits it.
     */
    suspend fun seriesBooks(
        id: Long,
        page: Int,
        size: Int,
        unit: String? = null,
    ): SeriesBooksPageDto = client.get(bookOrbitUrl(serverUrl, "series", id.toString(), "books")) {
        parameter("sort", "seriesIndex")
        parameter("order", "asc")
        parameter("page", page)
        parameter("size", size)
        optionalParameter("unit", unit)
    }.bodyOrThrow()

    /** [libraryId] narrows the list to one library's authors: null sends nothing. */
    @Suppress("LongParameterList") // One parameter per key of the route's query.
    suspend fun authors(
        page: Int,
        size: Int,
        sort: String,
        order: String,
        text: String? = null,
        libraryId: Long? = null,
    ): AuthorsPageDto = client.get(bookOrbitUrl(serverUrl, "authors")) {
        parameter("page", page)
        parameter("size", size)
        parameter("sort", sort)
        parameter("order", order)
        optionalParameter("q", text)
        optionalParameter("libraryId", libraryId)
    }.bodyOrThrow()

    suspend fun author(id: Long): AuthorSummaryDto =
        client.get(bookOrbitUrl(serverUrl, "authors", id.toString())).bodyOrThrow()

    /** [collapseLinked] exists since 3.10.0 and an older server refuses it: null sends nothing. */
    suspend fun authorBooks(
        id: Long,
        page: Int,
        size: Int,
        collapseLinked: Boolean? = null,
    ): BooksPageDto = client.get(bookOrbitUrl(serverUrl, "authors", id.toString(), "books")) {
        parameter("sort", "publishedYear")
        parameter("order", "desc")
        parameter("page", page)
        parameter("size", size)
        optionalParameter("collapseLinked", collapseLinked)
    }.bodyOrThrow()

    suspend fun collections(): List<CollectionDto> =
        client.get(bookOrbitUrl(serverUrl, "collections")).bodyOrThrow()

    suspend fun smartLists(): List<SmartScopeDto> =
        client.get(bookOrbitUrl(serverUrl, "smart-scopes")).bodyOrThrow()

    suspend fun book(id: Long): BookDetailDto =
        client.get(bookOrbitUrl(serverUrl, "books", id.toString())).bodyOrThrow()

    suspend fun readingProgress(bookId: Long): ReadingProgressListDto =
        client.get(bookOrbitUrl(serverUrl, "reading-progress")) {
            parameter("bookId", bookId)
        }.bodyOrThrow()

    suspend fun sessions(id: Long): SessionsDto =
        client.get(bookOrbitUrl(serverUrl, "books", id.toString(), "sessions")) {
            parameter("page", 1)
            parameter("pageSize", 1)
        }.bodyOrThrow()

    suspend fun sessionsPage(id: Long, page: Int, pageSize: Int): BookSessionsPageDto =
        client.get(bookOrbitUrl(serverUrl, "books", id.toString(), "sessions")) {
            parameter("page", page)
            parameter("pageSize", pageSize)
        }.bodyOrThrow()

    suspend fun storyGuide(
        fileId: Long,
        format: Int = 1,
        ifNoneMatch: String? = null,
    ): HttpResponse = client.get(
        bookOrbitUrl(serverUrl, "mobile", "books", "files", fileId.toString(), "story-guide"),
    ) {
        parameter("format", format)
        if (ifNoneMatch != null) header(HttpHeaders.IfNoneMatch, ifNoneMatch)
    }

    suspend fun seriesBooksOf(id: Long): List<RelatedBookDto> =
        client.get(bookOrbitUrl(serverUrl, "books", id.toString(), "series-books")).bodyOrThrow()

    suspend fun authorBooksOf(id: Long): List<RelatedBookDto> =
        client.get(bookOrbitUrl(serverUrl, "books", id.toString(), "author-books")).bodyOrThrow()

    suspend fun recommendations(id: Long): List<RelatedBookDto> =
        client.get(bookOrbitUrl(serverUrl, "books", id.toString(), "recommendations")).bodyOrThrow()

    suspend fun scroller(type: String, limit: Int): ScrollerDto =
        client.get(bookOrbitUrl(serverUrl, "dashboard", "scrollers", type)) {
            parameter("limit", limit)
        }.bodyOrThrow()

    suspend fun search(text: String, limit: Int): SearchDto =
        client.get(bookOrbitUrl(serverUrl, "search")) {
            parameter("q", text)
            parameter("limit", limit)
        }.bodyOrThrow()

    suspend fun genres(): GenreDistributionDto =
        client.get(bookOrbitUrl(serverUrl, "statistics", "genre-distribution")).bodyOrThrow()
}
