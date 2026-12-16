package app.tfdn.lirelle.core.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.TtsCaptionedAudio
import app.tfdn.lirelle.core.library.model.TtsChapterText
import app.tfdn.lirelle.core.library.model.TtsPreferences
import app.tfdn.lirelle.core.library.model.TtsProvider
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult

/**
 * Server-side captioned TTS read-along repository.
 * Only supported on BookOrbit servers with unlocked attestation-gated routes and at least one
 * configured TTS provider; other sources receive [NoOpTtsRepository].
 */
interface TtsRepository {
    /** True when the connected server supports captioned TTS and has at least one configured provider. */
    suspend fun supportsTts(): Boolean = false

    suspend fun providers(): ApiResult<List<TtsProvider>>

    suspend fun voices(providerId: String? = null): ApiResult<List<TtsVoice>>

    suspend fun bookPreferences(bookId: BookId): ApiResult<TtsPreferences>

    suspend fun saveBookPreferences(
        bookId: BookId,
        providerId: String,
        voiceId: String,
        speed: Double,
    ): ApiResult<TtsPreferences>

    suspend fun chapterText(fileId: FileId, chapterIndex: Int): ApiResult<TtsChapterText>

    suspend fun previewVoice(providerId: String, voiceId: String): ApiResult<ByteArray>

    suspend fun synthesizeCaptioned(
        text: String,
        providerId: String,
        voiceId: String,
        speed: Double,
        format: String = DefaultFormat,
    ): ApiResult<TtsCaptionedAudio>

    companion object {
        const val DefaultFormat = "mp3"
        const val MaxTextLength = 5_000
    }
}

/** Default repository for sources without server-side captioned TTS (Komga, Kavita, Audiobookshelf). */
object NoOpTtsRepository : TtsRepository {
    override suspend fun providers(): ApiResult<List<TtsProvider>> = ApiResult.Success(emptyList())

    override suspend fun voices(providerId: String?): ApiResult<List<TtsVoice>> = ApiResult.Success(emptyList())

    override suspend fun bookPreferences(bookId: BookId): ApiResult<TtsPreferences> =
        ApiResult.Failure(ApiError.Unexpected)

    override suspend fun saveBookPreferences(
        bookId: BookId,
        providerId: String,
        voiceId: String,
        speed: Double,
    ): ApiResult<TtsPreferences> = ApiResult.Failure(ApiError.Unexpected)

    override suspend fun chapterText(fileId: FileId, chapterIndex: Int): ApiResult<TtsChapterText> =
        ApiResult.Failure(ApiError.Unexpected)

    override suspend fun previewVoice(providerId: String, voiceId: String): ApiResult<ByteArray> =
        ApiResult.Failure(ApiError.Unexpected)

    override suspend fun synthesizeCaptioned(
        text: String,
        providerId: String,
        voiceId: String,
        speed: Double,
        format: String,
    ): ApiResult<TtsCaptionedAudio> = ApiResult.Failure(ApiError.Unexpected)
}
