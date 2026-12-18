package app.tfdn.lirelle.source.kavita.library

import app.tfdn.lirelle.source.kavita.library.dto.BrowsePersonDto
import app.tfdn.lirelle.source.kavita.library.dto.ChapterDto
import app.tfdn.lirelle.source.kavita.library.dto.GenreDto
import app.tfdn.lirelle.source.kavita.library.dto.ReadingListDto
import app.tfdn.lirelle.source.kavita.library.dto.ReadingListItemDto
import app.tfdn.lirelle.source.kavita.library.dto.RecentlyUpdatedDto
import app.tfdn.lirelle.source.kavita.library.dto.SearchResultDto
import app.tfdn.lirelle.source.kavita.library.dto.SeriesDto
import app.tfdn.lirelle.source.kavita.network.bodyOrThrow
import app.tfdn.lirelle.source.kavita.network.kavitaUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonObject

/**
 * Kavita's routes for Home's rows, reading lists, the search, the genres and the people, which [KavitaLibraryApi]
 * extends: one client for the whole library, its routes split across two classes.
 */
open class KavitaBrowseApi(protected val client: HttpClient) {

    internal suspend fun onDeck(
        serverUrl: String,
        page: Int,
        size: Int,
        libraryId: Int = 0,
        body: JsonObject = JsonObject(emptyMap()),
    ): KavitaPage<SeriesDto> = client.post(kavitaUrl(serverUrl, "api", "Series", "on-deck")) {
        parameter("PageNumber", page)
        parameter("PageSize", size)
        parameter("libraryId", libraryId)
        contentType(ContentType.Application.Json)
        setBody(body)
    }.pageOrThrow()

    internal suspend fun wantToRead(
        serverUrl: String,
        filter: JsonObject,
        page: Int,
        size: Int,
    ): KavitaPage<SeriesDto> = client.post(kavitaUrl(serverUrl, "api", "want-to-read", "v2")) {
        parameter("PageNumber", page)
        parameter("PageSize", size)
        contentType(ContentType.Application.Json)
        setBody(filter)
    }.pageOrThrow()

    internal suspend fun recentlyUpdated(
        serverUrl: String,
        page: Int,
        size: Int,
        body: JsonObject = JsonObject(emptyMap()),
    ): KavitaPage<RecentlyUpdatedDto> = client.post(kavitaUrl(serverUrl, "api", "Series", "recently-updated-series")) {
        parameter("PageNumber", page)
        parameter("PageSize", size)
        contentType(ContentType.Application.Json)
        setBody(body)
    }.pageOrThrow()

    internal suspend fun continuePoint(serverUrl: String, seriesId: Int): ChapterDto =
        client.get(kavitaUrl(serverUrl, "api", "Reader", "continue-point")) {
            parameter("seriesId", seriesId)
        }.bodyOrThrow()

    internal suspend fun readingLists(
        serverUrl: String,
        page: Int,
        size: Int,
        promoted: Boolean = true,
        byLastModified: Boolean = false,
    ): KavitaPage<ReadingListDto> = client.post(kavitaUrl(serverUrl, "api", "ReadingList", "lists")) {
        parameter("PageNumber", page)
        parameter("PageSize", size)
        parameter("includePromoted", promoted)
        parameter("sortByLastModified", byLastModified)
        contentType(ContentType.Application.Json)
        setBody(JsonObject(emptyMap()))
    }.pageOrThrow()

    internal suspend fun readingListItems(serverUrl: String, id: Int): List<ReadingListItemDto> =
        client.get(kavitaUrl(serverUrl, "api", "ReadingList", "items")) {
            parameter("readingListId", id)
        }.bodyOrThrow()

    internal suspend fun search(
        serverUrl: String,
        text: String,
        chapters: Boolean = true,
    ): SearchResultDto = client.get(kavitaUrl(serverUrl, "api", "Search", "search")) {
        parameter("queryString", text)
        parameter("includeChapterAndFiles", chapters)
    }.bodyOrThrow()

    internal suspend fun genres(serverUrl: String): List<GenreDto> =
        client.get(kavitaUrl(serverUrl, "api", "Metadata", "genres")).bodyOrThrow()

    internal suspend fun persons(
        serverUrl: String,
        filter: JsonObject,
        page: Int,
        size: Int,
    ): KavitaPage<BrowsePersonDto> = client.post(kavitaUrl(serverUrl, "api", "Person", "all")) {
        parameter("PageNumber", page)
        parameter("PageSize", size)
        contentType(ContentType.Application.Json)
        setBody(filter)
    }.pageOrThrow()

    /** A person by name; 404 (or 204) for a name the server does not know, or does not show this account. */
    suspend fun person(serverUrl: String, name: String): HttpResponse =
        client.get(kavitaUrl(serverUrl, "api", "Person")) {
            url.encodedParameters.append("name", name.encodeURLParameter(spaceToPlus = false))
        }
}
