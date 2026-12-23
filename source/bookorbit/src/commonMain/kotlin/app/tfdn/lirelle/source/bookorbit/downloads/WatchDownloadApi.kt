package app.tfdn.lirelle.source.bookorbit.downloads

import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable

/** BookOrbit smartwatch download ticket routes. Paths are relative to `<server>/api/v1/`. */
internal class WatchDownloadApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun create(body: CreateWatchDownloadRequest): WatchDownloadTicketResponseDto =
        client.post(bookOrbitUrl(serverUrl, "watch-downloads")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    suspend fun createMediaOverlay(
        body: CreateWatchMediaOverlayDownloadRequest,
    ): WatchMediaOverlayDownloadTicketResponseDto =
        client.post(bookOrbitUrl(serverUrl, "watch-downloads", "media-overlay")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()
}

@Serializable
internal data class CreateWatchDownloadRequest(
    val bookId: Long,
    val fileIds: List<Long>,
)

@Serializable
internal data class WatchDownloadTicketFileDto(
    val fileId: Long,
    val format: String,
    val sizeBytes: Long,
    val downloadPath: String,
)

@Serializable
internal data class WatchDownloadTicketResponseDto(
    val token: String,
    val expiresAt: String,
    val files: List<WatchDownloadTicketFileDto>,
    val coverPath: String? = null,
)

@Serializable
internal data class CreateWatchMediaOverlayDownloadRequest(
    val bookId: Long,
    val fileId: Long,
    val hrefs: List<String>,
)

@Serializable
internal data class WatchMediaOverlayDownloadTicketFileDto(
    val href: String,
    val mediaType: String,
    val sizeBytes: Long,
    val downloadPath: String,
)

@Serializable
internal data class WatchMediaOverlayDownloadTicketResponseDto(
    val token: String,
    val expiresAt: String,
    val files: List<WatchMediaOverlayDownloadTicketFileDto>,
    val coverPath: String? = null,
)
