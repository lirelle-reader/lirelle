package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.PreviewVoiceRequest
import app.tfdn.lirelle.source.bookorbit.library.dto.SynthesizeTtsRequest
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsCaptionedSpeechDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsChapterTextDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsPreferencesDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsProviderDto
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsVoiceDto
import app.tfdn.lirelle.source.bookorbit.library.dto.UpdateTtsPreferencesRequest
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** BookOrbit server-side captioned TTS endpoints (relative to `<server>/api/v1/`). */
internal interface TtsApi {

    @GET("tts/providers")
    suspend fun providers(): List<TtsProviderDto>

    @GET("tts/voices")
    suspend fun voices(@Query("providerId") providerId: String? = null): List<TtsVoiceDto>

    @GET("tts/preferences/book/{bookId}")
    suspend fun bookPreferences(@Path("bookId") bookId: Long): TtsPreferencesDto

    @PUT("tts/preferences/book/{bookId}")
    suspend fun saveBookPreferences(
        @Path("bookId") bookId: Long,
        @Body body: UpdateTtsPreferencesRequest,
    ): TtsPreferencesDto

    @GET("tts/text/{bookFileId}/{chapterIndex}")
    suspend fun chapterText(
        @Path("bookFileId") bookFileId: Long,
        @Path("chapterIndex") chapterIndex: Int,
    ): TtsChapterTextDto

    @POST("tts/preview")
    suspend fun previewVoice(@Body body: PreviewVoiceRequest): ResponseBody

    @POST("tts/synthesize/captioned")
    suspend fun synthesizeCaptioned(@Body body: SynthesizeTtsRequest): TtsCaptionedSpeechDto
}
