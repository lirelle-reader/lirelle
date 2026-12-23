package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.BookRatingDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NextVolumeAnswerDto
import app.tfdn.lirelle.source.bookorbit.library.dto.PositionWriteResultsDto
import app.tfdn.lirelle.source.bookorbit.library.dto.PositionWritesDto
import app.tfdn.lirelle.source.bookorbit.library.dto.PositionsDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ReadCawpileResultDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ReadingAttemptsDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ReadingSessionWriteDto
import app.tfdn.lirelle.source.bookorbit.network.SaveCawpileRequestDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.ensureSuccess
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

/** The reader's routes, relative to `<server>/api/v1/`. None is restricted to the official apps. */
@Suppress("TooManyFunctions")
internal class ReaderApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun positions(fileId: Long): PositionsDto =
        client.get(bookOrbitUrl(serverUrl, "reading-progress")) {
            parameter("fileId", fileId)
        }.bodyOrThrow()

    suspend fun savePositions(writes: PositionWritesDto): PositionWriteResultsDto =
        client.put(bookOrbitUrl(serverUrl, "reading-progress")) {
            contentType(ContentType.Application.Json)
            setBody(writes)
        }.bodyOrThrow()

    /** Answers 204. */
    suspend fun saveSession(fileId: Long, session: ReadingSessionWriteDto) {
        client.post(bookOrbitUrl(serverUrl, "books", "files", fileId.toString(), "sessions")) {
            contentType(ContentType.Application.Json)
            setBody(session)
        }.ensureSuccess()
    }

    /** Newest first. */
    suspend fun readingAttempts(bookId: Long): ReadingAttemptsDto =
        client.get(bookOrbitUrl(serverUrl, "books", bookId.toString(), "reading-attempts")).bodyOrThrow()

    /**
     * [rating] is `{"rating": 0.5..5}` (or `1..5`) or `{"rating": null}`;
     * a JSON object so that the null is written.
     */
    suspend fun rate(attemptId: Long, rating: JsonObject) {
        client.patch(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString(), "rating")) {
            contentType(ContentType.Application.Json)
            setBody(rating)
        }.ensureSuccess()
    }

    /** Since BookOrbit 3.11.0 (`personal-book-rating`): sets or clears the reader's personal rating for a book. */
    suspend fun rateBook(bookId: Long, rating: JsonObject): BookRatingDto =
        client.patch(bookOrbitUrl(serverUrl, "books", bookId.toString(), "personal-rating")) {
            contentType(ContentType.Application.Json)
            setBody(rating)
        }.bodyOrThrow()

    /** Since BookOrbit 3.13.0 (`cawpile-ratings`): saves a CAWPILE rating on a book. */
    suspend fun saveBookCawpile(bookId: Long, body: SaveCawpileRequestDto): BookRatingDto =
        client.put(bookOrbitUrl(serverUrl, "books", bookId.toString(), "cawpile")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    /** Since BookOrbit 3.13.0 (`cawpile-ratings`): removes a book's CAWPILE rating, keeping its stars. */
    suspend fun deleteBookCawpile(bookId: Long): BookRatingDto =
        client.delete(bookOrbitUrl(serverUrl, "books", bookId.toString(), "cawpile")).bodyOrThrow()

    /** Since BookOrbit 3.13.0 (`cawpile-ratings`): saves a CAWPILE rating on a reading attempt. */
    suspend fun saveReadCawpile(attemptId: Long, body: SaveCawpileRequestDto): ReadCawpileResultDto =
        client.put(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString(), "cawpile")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    /** Since BookOrbit 3.13.0 (`cawpile-ratings`): removes a reading attempt's CAWPILE rating. */
    suspend fun deleteReadCawpile(attemptId: Long): ReadCawpileResultDto =
        client.delete(bookOrbitUrl(serverUrl, "reading-history", attemptId.toString(), "cawpile")).bodyOrThrow()

    /** [formatGroup] is `epub` or `cbx` here; the server also knows `pdf` and `audio`. */
    suspend fun nextVolume(seriesId: Long, bookId: Long, formatGroup: String): NextVolumeAnswerDto =
        client.get(bookOrbitUrl(serverUrl, "series", seriesId.toString(), "books", bookId.toString(), "next")) {
            parameter("formatGroup", formatGroup)
        }.bodyOrThrow()

    /** Streamed: a book can be hundreds of megabytes and must never be held in memory. */
    suspend fun <T> streamFile(fileId: Long, block: suspend (HttpResponse) -> T): T =
        client.prepareGet(bookOrbitUrl(serverUrl, "books", "files", fileId.toString(), "serve")).execute(block)

    /** A read-along EPUB without its audio; same chapters and paths as the original. Slow the first time. */
    suspend fun <T> streamAudiolessFile(fileId: Long, block: suspend (HttpResponse) -> T): T =
        client.prepareGet(
            bookOrbitUrl(serverUrl, "books", "files", fileId.toString(), "audioless-epub", "download"),
        ).execute(block)
}
