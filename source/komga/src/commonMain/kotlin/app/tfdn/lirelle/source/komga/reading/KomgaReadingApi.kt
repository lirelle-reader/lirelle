package app.tfdn.lirelle.source.komga.reading

import app.tfdn.lirelle.source.komga.network.KomgaHttpException
import app.tfdn.lirelle.source.komga.network.bodyOrThrow
import app.tfdn.lirelle.source.komga.network.dto.BookDto
import app.tfdn.lirelle.source.komga.network.komgaUrl
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable

/**
 * What a Komga profile reads and writes of its reading of a book, relative to the server's address, with its key.
 * The place is the book's read progress; it is written as a Readium progression, which Komga refuses (409) when it
 * holds a newer one. The answers whose status says something besides success are given whole.
 */
class KomgaReadingApi(private val client: HttpClient) {

    internal suspend fun book(serverUrl: String, bookId: String): BookDto =
        client.get(komgaUrl(serverUrl, "api", "v1", "books", bookId)).bodyOrThrow()

    /** 204 when taken, 409 when Komga holds a place read later. */
    internal suspend fun saveProgression(
        serverUrl: String,
        bookId: String,
        progression: ProgressionDto,
    ): HttpStatusCode =
        client.put(komgaUrl(serverUrl, "api", "v1", "books", bookId, "progression")) {
            contentType(ContentType.Application.Json)
            setBody(progression)
        }.status

    /** The place Komga holds, with when it was read; null (204) when the book was never opened. */
    internal suspend fun progression(serverUrl: String, bookId: String): StoredProgressionDto? {
        val response = client.get(komgaUrl(serverUrl, "api", "v1", "books", bookId, "progression"))
        if (response.status == HttpStatusCode.NoContent) return null
        if (!response.status.isSuccess()) throw KomgaHttpException(response.status.value)
        return response.body()
    }

    /** The Readium positions of an EPUB; each entry is a valid locator for [saveProgression]. */
    internal suspend fun positions(serverUrl: String, bookId: String): PositionsDto =
        client.get(komgaUrl(serverUrl, "api", "v1", "books", bookId, "positions")).bodyOrThrow()

    /** The series' next book; null (404) after its last. */
    internal suspend fun next(serverUrl: String, bookId: String): BookDto? {
        val response = client.get(komgaUrl(serverUrl, "api", "v1", "books", bookId, "next"))
        if (response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.NoContent) return null
        if (!response.status.isSuccess()) throw KomgaHttpException(response.status.value)
        return response.body()
    }
}

/**
 * A place written to Komga (`R2Progression`): when the place was reached, by which device, and where.
 */
@Serializable
internal data class ProgressionDto(val modified: String, val device: DeviceDto, val locator: LocatorDto)

/** The device a place was read on, as Komga keeps and shows it. */
@Serializable
internal data class DeviceDto(val id: String, val name: String)

/** Where in the book (`R2Locator`): the page's or resource's address and format. */
@Serializable
internal data class LocatorDto(val href: String, val type: String, val locations: LocationsDto)

/**
 * Where in the book: the page or position from 1 ([position]), the share within an EPUB resource ([progression],
 * required by Komga for EPUBs and omitted for comics and PDFs), and how far into the book it is ([totalProgression],
 * 0 to 1). Komga requires [fragments].
 */
@Serializable
internal data class LocationsDto(
    val fragments: List<String>,
    val position: Int? = null,
    val progression: Double? = null,
    val totalProgression: Double,
)

/** Komga's Readium positions of an EPUB (`/positions`). */
@Serializable
internal data class PositionsDto(val total: Int = 0, val positions: List<PositionLocatorDto> = emptyList())

/** One Readium position of an EPUB: its relative [href], its [type], and its [locations]. */
@Serializable
internal data class PositionLocatorDto(
    val href: String = "",
    val type: String = "",
    val locations: PositionLocationsDto = PositionLocationsDto(),
)

@Serializable
internal data class PositionLocationsDto(
    val progression: Double? = null,
    val position: Int? = null,
    val totalProgression: Double? = null,
)

/** What the app reads of the place Komga holds: when it was read, on which device, and where. */
@Serializable
internal data class StoredProgressionDto(
    val modified: String? = null,
    val device: StoredDeviceDto? = null,
    val locator: StoredLocatorDto? = null,
)

@Serializable
internal data class StoredDeviceDto(val id: String? = null)

@Serializable
internal data class StoredLocatorDto(val href: String? = null, val locations: StoredLocationsDto? = null)

/** Where in the book: the page/position from 1, the resource progression, and the total progression (0..1). */
@Serializable
internal data class StoredLocationsDto(
    val position: Int? = null,
    val progression: Double? = null,
    val totalProgression: Double? = null,
)
