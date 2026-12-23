package app.tfdn.lirelle.source.bookorbit.history

import app.tfdn.lirelle.source.bookorbit.history.dto.MarksDto
import app.tfdn.lirelle.source.bookorbit.history.dto.RatingResultDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ReadingHistoryPageDto
import app.tfdn.lirelle.source.bookorbit.history.dto.ReadingSummaryDto
import app.tfdn.lirelle.source.bookorbit.network.SaveCawpileRequestDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.ensureSuccess
import app.tfdn.lirelle.source.bookorbit.network.optionalParameter
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

/** The reading-history routes, relative to `<server>/api/v1/`. None is restricted to the official apps. */
internal class HistoryApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    /** [outcomes] is comma-joined, null for the server default (completed reads); [sort] is `newest` or `oldest`. */
    suspend fun log(
        year: Int?,
        outcomes: String?,
        sort: String,
        offset: Int,
        limit: Int,
    ): ReadingHistoryPageDto = client.get(bookOrbitUrl(serverUrl, "reading-history")) {
        optionalParameter("year", year)
        optionalParameter("outcomes", outcomes)
        parameter("sort", sort)
        parameter("offset", offset)
        parameter("limit", limit)
    }.bodyOrThrow()

    suspend fun summary(year: Int?): ReadingSummaryDto =
        client.get(bookOrbitUrl(serverUrl, "reading-history", "summary")) {
            optionalParameter("year", year)
        }.bodyOrThrow()

    suspend fun marks(attemptId: Long): MarksDto =
        client.get(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString(), "marks")).bodyOrThrow()

    /** [rating] is `{"rating": 1..5}` or `{"rating": null}`; a JSON object so that the null is written. */
    suspend fun rate(attemptId: Long, rating: JsonObject): RatingResultDto =
        client.patch(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString(), "rating")) {
            contentType(ContentType.Application.Json)
            setBody(rating)
        }.bodyOrThrow()

    /** Since BookOrbit 3.13.0 (`cawpile-ratings`): saves a CAWPILE rating on a reading-history entry. */
    suspend fun saveCawpile(attemptId: Long, body: SaveCawpileRequestDto): RatingResultDto =
        client.put(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString(), "cawpile")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    /** Since BookOrbit 3.13.0 (`cawpile-ratings`): deletes a reading-history entry's CAWPILE rating. */
    suspend fun deleteCawpile(attemptId: Long): RatingResultDto =
        client.delete(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString(), "cawpile")).bodyOrThrow()

    /** Permanently deletes a reading-history entry for a book removed from the server (204 No Content). */
    suspend fun remove(attemptId: Long) {
        client.delete(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString())).ensureSuccess()
    }
}
