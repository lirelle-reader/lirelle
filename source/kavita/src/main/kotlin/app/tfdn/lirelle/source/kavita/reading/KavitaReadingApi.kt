package app.tfdn.lirelle.source.kavita.reading

import app.tfdn.lirelle.source.kavita.library.KavitaPage
import app.tfdn.lirelle.source.kavita.library.dto.HistoryItemDto
import app.tfdn.lirelle.source.kavita.library.pageOrThrow
import app.tfdn.lirelle.source.kavita.network.bodyOrThrow
import app.tfdn.lirelle.source.kavita.network.kavitaUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType

/**
 * Kavita's routes of reading, relative to the server's address. Saving a progress answers [HttpResponse]:
 * Kavita answers 200 with a bare `true` or with nothing, depending on its version, and neither is read.
 */
class KavitaReadingApi(private val client: HttpClient) {

    internal suspend fun progress(serverUrl: String, chapterId: Int): ProgressDto =
        client.get(kavitaUrl(serverUrl, "api", "Reader", "get-progress")) {
            parameter("chapterId", chapterId)
        }.bodyOrThrow()

    internal suspend fun saveProgress(serverUrl: String, progress: ProgressWriteDto): HttpResponse =
        client.post(kavitaUrl(serverUrl, "api", "Reader", "progress")) {
            contentType(ContentType.Application.Json)
            setBody(progress)
        }

    internal suspend fun chapterInfo(serverUrl: String, chapterId: Int): ChapterInfoDto =
        client.get(kavitaUrl(serverUrl, "api", "Reader", "chapter-info")) {
            parameter("chapterId", chapterId)
        }.bodyOrThrow()

    /** A page, from 0; the key goes in the address (the authenticated client adds it). */
    suspend fun streamPage(
        serverUrl: String,
        chapterId: Int,
        page: Int,
        block: suspend (HttpResponse) -> Unit,
    ) {
        client.prepareGet(kavitaUrl(serverUrl, "api", "Reader", "image")) {
            parameter("chapterId", chapterId)
            parameter("page", page)
        }.execute(block)
    }

    /** A chapter's PDF file, whole; no right to download needed. */
    suspend fun streamPdf(
        serverUrl: String,
        chapterId: Int,
        block: suspend (HttpResponse) -> Unit,
    ) {
        client.prepareGet(kavitaUrl(serverUrl, "api", "Reader", "pdf")) {
            parameter("chapterId", chapterId)
        }.execute(block)
    }

    /** A chapter's file, or a zip of its files when it has several; needs the right to download. */
    suspend fun streamDownload(
        serverUrl: String,
        chapterId: Int,
        block: suspend (HttpResponse) -> Unit,
    ) {
        client.prepareGet(kavitaUrl(serverUrl, "api", "Download", "chapter")) {
            parameter("chapterId", chapterId)
        }.execute(block)
    }

    internal suspend fun history(
        serverUrl: String,
        libraries: List<Int>,
        zone: String,
        page: Int,
        size: Int,
    ): KavitaPage<HistoryItemDto> = client.get(kavitaUrl(serverUrl, "api", "Stats", "reading-history")) {
        libraries.forEach { parameter("Libraries", it) }
        parameter("TimeZoneId", zone)
        parameter("PageNumber", page)
        parameter("PageSize", size)
    }.pageOrThrow()
}
