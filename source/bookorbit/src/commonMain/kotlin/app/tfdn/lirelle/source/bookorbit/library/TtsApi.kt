package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.PreviewVoiceRequest
import app.tfdn.lirelle.source.bookorbit.library.dto.SynthesizeTtsRequest
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsCaptionedSpeechDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsChapterTextDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsPreferencesDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsProviderDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsVoiceDto
import app.tfdn.lirelle.source.bookorbit.library.dto.UpdateTtsPreferencesRequest
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookOrbitUrl
import app.tfdn.lirelle.source.bookorbit.network.ensureSuccess
import app.tfdn.lirelle.source.bookorbit.network.optionalParameter
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray

/** BookOrbit server-side captioned TTS endpoints (relative to `<server>/api/v1/`). */
internal class TtsApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    suspend fun providers(): List<TtsProviderDto> =
        client.get(bookOrbitUrl(serverUrl, "tts", "providers")).bodyOrThrow()

    suspend fun voices(providerId: String? = null): List<TtsVoiceDto> =
        client.get(bookOrbitUrl(serverUrl, "tts", "voices")) {
            optionalParameter("providerId", providerId)
        }.bodyOrThrow()

    suspend fun bookPreferences(bookId: Long): TtsPreferencesDto =
        client.get(bookOrbitUrl(serverUrl, "tts", "preferences", "book", bookId.toString())).bodyOrThrow()

    suspend fun saveBookPreferences(bookId: Long, body: UpdateTtsPreferencesRequest): TtsPreferencesDto =
        client.put(bookOrbitUrl(serverUrl, "tts", "preferences", "book", bookId.toString())) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    suspend fun chapterText(bookFileId: Long, chapterIndex: Int): TtsChapterTextDto =
        client.get(bookOrbitUrl(serverUrl, "tts", "text", bookFileId.toString(), chapterIndex.toString())).bodyOrThrow()

    suspend fun previewVoice(body: PreviewVoiceRequest): ByteArray =
        client.preparePost(bookOrbitUrl(serverUrl, "tts", "preview")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.execute { response ->
            response.ensureSuccess()
            val channel = response.bodyAsChannel()
            val bytes = channel.readRemaining().readByteArray()
            channel.closedCause?.let { throw it }
            bytes
        }

    suspend fun synthesizeCaptioned(body: SynthesizeTtsRequest): TtsCaptionedSpeechDto =
        client.post(bookOrbitUrl(serverUrl, "tts", "synthesize", "captioned")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()
}
