package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.EpubInfoDto
import app.tfdn.lirelle.source.bookorbit.library.dto.MediaOverlayMapDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter

/** The read-along routes, relative to `<server>/api/v1/`. None is restricted to the official apps. */
internal class ReadAlongApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    /** Large: several megabytes for a long book. */
    suspend fun mediaOverlay(bookId: Long, fileId: Long): MediaOverlayMapDto =
        client.get(bookOrbitUrl(serverUrl, "epub", bookId.toString(), "media-overlay")) {
            parameter("fileId", fileId)
        }.bodyOrThrow()

    suspend fun info(bookId: Long, fileId: Long): EpubInfoDto =
        client.get(bookOrbitUrl(serverUrl, "epub", bookId.toString(), "info")) {
            parameter("fileId", fileId)
        }.bodyOrThrow()
}
