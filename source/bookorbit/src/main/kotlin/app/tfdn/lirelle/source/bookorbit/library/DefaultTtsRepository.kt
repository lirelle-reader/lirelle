package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.model.TtsCaptionedAudio
import app.tfdn.lirelle.core.library.model.TtsChapterBlock
import app.tfdn.lirelle.core.library.model.TtsChapterText
import app.tfdn.lirelle.core.library.model.TtsPreferences
import app.tfdn.lirelle.core.library.model.TtsProvider
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.model.TtsWordTiming
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.library.dto.PreviewVoiceRequest
import app.tfdn.lirelle.source.bookorbit.library.dto.SynthesizeTtsRequest
import app.tfdn.lirelle.source.bookorbit.library.dto.TtsPreferencesDto
import app.tfdn.lirelle.source.bookorbit.library.dto.UpdateTtsPreferencesRequest
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookOrbit
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DefaultTtsRepository(
    private val api: ApiProvider<TtsApi>,
    private val errors: ErrorMapper,
    private val features: ServerFeatures,
    private val serverUrl: () -> String?,
) : TtsRepository {

    override suspend fun supportsTts(): Boolean {
        if (!features.supportsAttestedRoutes()) return false
        val result = providers()
        return result is ApiResult.Success && result.value.isNotEmpty()
    }

    override suspend fun providers(): ApiResult<List<TtsProvider>> = call { remote ->
        remote.providers().map { TtsProvider(id = it.id, name = it.name) }
    }

    override suspend fun voices(providerId: String?): ApiResult<List<TtsVoice>> = call { remote ->
        remote.voices(providerId).map {
            TtsVoice(
                id = it.id,
                name = it.name,
                shortName = it.shortName,
                language = it.language,
                locale = it.locale,
                gender = it.gender,
                providerId = it.providerId,
                providerName = it.providerName,
            )
        }
    }

    override suspend fun bookPreferences(bookId: BookId): ApiResult<TtsPreferences> = call { remote ->
        remote.bookPreferences(bookId.bookOrbit()).toModel()
    }

    override suspend fun saveBookPreferences(
        bookId: BookId,
        providerId: String,
        voiceId: String,
        speed: Double,
    ): ApiResult<TtsPreferences> = call { remote ->
        remote.saveBookPreferences(
            bookId = bookId.bookOrbit(),
            body = UpdateTtsPreferencesRequest(providerId = providerId, voiceId = voiceId, speed = speed),
        ).toModel()
    }

    override suspend fun chapterText(fileId: FileId, chapterIndex: Int): ApiResult<TtsChapterText> = call { remote ->
        val dto = remote.chapterText(fileId.bookOrbit(), chapterIndex)
        TtsChapterText(
            chapterIndex = dto.chapterIndex,
            blocks = dto.sentences.map { TtsChapterBlock(index = it.index, text = it.text) },
        )
    }

    override suspend fun previewVoice(providerId: String, voiceId: String): ApiResult<ByteArray> = call { remote ->
        remote.previewVoice(PreviewVoiceRequest(providerId = providerId, voiceId = voiceId)).use { it.bytes() }
    }

    override suspend fun synthesizeCaptioned(
        text: String,
        providerId: String,
        voiceId: String,
        speed: Double,
        format: String,
    ): ApiResult<TtsCaptionedAudio> = call { remote ->
        val dto = remote.synthesizeCaptioned(
            SynthesizeTtsRequest(
                text = text.take(TtsRepository.MaxTextLength),
                voiceId = voiceId,
                providerId = providerId,
                speed = speed,
                format = format,
            ),
        )
        val audioBytes = withContext(Dispatchers.Default) {
            Base64.Default.decode(dto.audio)
        }
        TtsCaptionedAudio(
            audioBytes = audioBytes,
            format = dto.format,
            words = dto.words.map { TtsWordTiming(it.word, it.startTime, it.endTime) },
        )
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> call(block: suspend (TtsApi) -> T): ApiResult<T> {
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        if (!features.supportsAttestedRoutes()) return ApiResult.Failure(ApiError.Unexpected)
        return errors.call(CallKind.Authenticated) {
            try {
                block(remote)
            } catch (throwable: Exception) {
                if (errors.isAttestationRefused(throwable)) {
                    features.markAttestedRoutesLocked()
                }
                throw throwable
            }
        }
    }
}

private fun TtsPreferencesDto.toModel() = TtsPreferences(
    providerId = providerId,
    voiceId = voiceId,
    speed = speed,
    isBookOverride = isBookOverride,
)
