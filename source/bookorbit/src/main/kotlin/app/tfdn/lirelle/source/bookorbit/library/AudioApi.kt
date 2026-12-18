package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.AudioManifestDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ListeningSessionWriteDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NextVolumeAnswerDto
import app.tfdn.lirelle.source.bookorbit.library.dto.PlaybackWriteDto
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.ensureSuccess
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray

/** The audiobook routes, relative to `<server>/api/v1/`. None is restricted to the official apps. */
internal class AudioApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun manifest(bookId: Long): AudioManifestDto =
        client.get(bookOrbitUrl(serverUrl, "audiobooks", bookId.toString(), "manifest")).bodyOrThrow()

    /** Answers 200 with an empty body when there is no state yet, so the body is read as text. */
    suspend fun playbackState(bookId: Long): String =
        client.prepareGet(bookOrbitUrl(serverUrl, "audiobooks", bookId.toString(), "playback-state"))
            .execute { response ->
                response.ensureSuccess()
                val channel = response.bodyAsChannel()
                val bytes = channel.readRemaining().readByteArray()
                channel.closedCause?.let { throw it }
                bytes.decodeToString()
            }

    /** An [HttpResponse], because 409 (revision conflict) and 412 (manifest changed) are answers, not failures. */
    suspend fun savePlaybackState(bookId: Long, write: PlaybackWriteDto): HttpResponse =
        client.put(bookOrbitUrl(serverUrl, "audiobooks", bookId.toString(), "playback-state")) {
            contentType(ContentType.Application.Json)
            setBody(write)
        }

    /** Answers 204. */
    suspend fun saveSession(fileId: Long, session: ListeningSessionWriteDto) {
        client.post(bookOrbitUrl(serverUrl, "books", "files", fileId.toString(), "sessions")) {
            contentType(ContentType.Application.Json)
            setBody(session)
        }.ensureSuccess()
    }

    suspend fun nextVolume(seriesId: Long, bookId: Long): NextVolumeAnswerDto =
        client.get(bookOrbitUrl(serverUrl, "series", seriesId.toString(), "books", bookId.toString(), "next")) {
            parameter("formatGroup", "audio")
        }.bodyOrThrow()
}
