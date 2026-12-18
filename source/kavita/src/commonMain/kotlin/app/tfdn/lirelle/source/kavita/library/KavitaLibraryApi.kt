package app.tfdn.lirelle.source.kavita.library

import app.tfdn.lirelle.source.kavita.library.dto.ChapterDto
import app.tfdn.lirelle.source.kavita.library.dto.HistoryItemDto
import app.tfdn.lirelle.source.kavita.library.dto.LibraryDto
import app.tfdn.lirelle.source.kavita.library.dto.ReadingProfileDto
import app.tfdn.lirelle.source.kavita.library.dto.SeriesDetailDto
import app.tfdn.lirelle.source.kavita.library.dto.SeriesDto
import app.tfdn.lirelle.source.kavita.library.dto.SeriesMetadataDto
import app.tfdn.lirelle.source.kavita.library.dto.VolumeDto
import app.tfdn.lirelle.source.kavita.network.KavitaJson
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
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * One page of a list Kavita gives by pages, with the total from its `Pagination` header (`null` when absent or
 * unreadable).
 */
internal data class KavitaPage<T>(val items: List<T>, val totalItems: Int?)

/**
 * Kavita's routes the library reads, relative to the server's address. A list is asked by page, the first being 1,
 * and its total comes in the `Pagination` header ([parseTotalItems]): those answer a [KavitaPage]. The lists that
 * take a filter are sent one of [seriesFilter] or [personFilter]; the others an empty body, as Kavita's own page
 * does. Home's rows, reading lists, the search, the genres and the people are in [KavitaBrowseApi], which it extends.
 */
class KavitaLibraryApi(client: HttpClient) : KavitaBrowseApi(client) {

    internal suspend fun libraries(serverUrl: String): List<LibraryDto> =
        client.get(kavitaUrl(serverUrl, "api", "Library", "libraries")).bodyOrThrow()

    internal suspend fun series(
        serverUrl: String,
        filter: JsonObject,
        page: Int,
        size: Int,
    ): KavitaPage<SeriesDto> = client.post(kavitaUrl(serverUrl, "api", "Series", "all-v2")) {
        parameter("PageNumber", page)
        parameter("PageSize", size)
        contentType(ContentType.Application.Json)
        setBody(filter)
    }.pageOrThrow()

    internal suspend fun oneSeries(serverUrl: String, seriesId: Int): SeriesDto =
        client.get(kavitaUrl(serverUrl, "api", "Series", seriesId.toString())).bodyOrThrow()

    internal suspend fun detail(serverUrl: String, seriesId: Int): SeriesDetailDto =
        client.get(kavitaUrl(serverUrl, "api", "Series", "series-detail")) {
            parameter("seriesId", seriesId)
        }.bodyOrThrow()

    internal suspend fun metadata(serverUrl: String, seriesId: Int): SeriesMetadataDto =
        client.get(kavitaUrl(serverUrl, "api", "Series", "metadata")) {
            parameter("seriesId", seriesId)
        }.bodyOrThrow()

    internal suspend fun volume(serverUrl: String, volumeId: Int): VolumeDto =
        client.get(kavitaUrl(serverUrl, "api", "Volume")) {
            parameter("volumeId", volumeId)
        }.bodyOrThrow()

    internal suspend fun chapter(serverUrl: String, chapterId: Int): ChapterDto =
        client.get(kavitaUrl(serverUrl, "api", "Chapter")) {
            parameter("chapterId", chapterId)
        }.bodyOrThrow()

    internal suspend fun seriesOfChapter(serverUrl: String, chapterId: Int): SeriesDto =
        client.get(kavitaUrl(serverUrl, "api", "Search", "series-for-chapter")) {
            parameter("chapterId", chapterId)
        }.bodyOrThrow()

    internal suspend fun readingProfile(serverUrl: String, libraryId: Int, seriesId: Int): ReadingProfileDto =
        client.get(
            kavitaUrl(serverUrl, "api", "reading-profile", libraryId.toString(), seriesId.toString()),
        ).bodyOrThrow()

    /** A series' reading sessions, from Kavita 0.9 (0.8.9 answers 404), told in the calendar of [zone]. */
    internal suspend fun seriesHistory(
        serverUrl: String,
        seriesId: Int,
        zone: String,
        page: Int,
        size: Int,
    ): KavitaPage<HistoryItemDto> =
        client.get(kavitaUrl(serverUrl, "api", "Stats", "reading-history", "series", seriesId.toString())) {
            parameter("tzId", zone)
            parameter("PageNumber", page)
            parameter("PageSize", size)
        }.pageOrThrow()
}

/** Deserialises a paginated list answer and reads its `Pagination` header. */
internal suspend inline fun <reified T> HttpResponse.pageOrThrow(): KavitaPage<T> =
    KavitaPage(bodyOrThrow(), parseTotalItems(headers[PaginationHeader]))

/**
 * How many items the whole list holds, as its `Pagination` header says
 * (`{"currentPage":1,"itemsPerPage":20,"totalItems":453,"totalPages":23}`); null when there is none, or none that
 * can be read.
 */
internal fun parseTotalItems(header: String?): Int? {
    if (header == null) return null
    return try {
        (KavitaJson.parseToJsonElement(header) as? JsonObject)?.get("totalItems")?.jsonPrimitive?.intOrNull
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private const val PaginationHeader = "Pagination"
