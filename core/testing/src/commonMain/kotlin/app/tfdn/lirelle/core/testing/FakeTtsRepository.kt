package app.tfdn.lirelle.core.testing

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

private const val SampleWordDurationSec = 0.3
private val SampleAudioBytes = byteArrayOf(1, 2)

/** In-memory [TtsRepository] for unit and Compose UI tests. */
class FakeTtsRepository(
    var supported: Boolean = true,
) : TtsRepository {

    var providerList: List<TtsProvider> = listOf(TtsProvider("kokoro", "Kokoro"))
    var voiceList: List<TtsVoice> = listOf(
        TtsVoice("ff_siwis", "Siwis", "Siwis", "French", "fr-FR", "Female", "kokoro", "Kokoro"),
        TtsVoice("af_heart", "Heart", "Heart", "English", "en-US", "Female", "kokoro", "Kokoro"),
    )
    var preferences: TtsPreferences = TtsPreferences("kokoro", "ff_siwis", 1.0, false)
    val chapters: MutableMap<Int, List<TtsChapterBlock>> = mutableMapOf(
        0 to listOf(
            TtsChapterBlock(0, "First paragraph of the chapter."),
            TtsChapterBlock(1, "Second paragraph of the chapter."),
        ),
    )
    var nextError: ApiError? = null
    var synthesizeError: ApiError? = null
    val synthesizedTexts = mutableListOf<String>()
    val previewedVoices = mutableListOf<Pair<String, String>>()

    override suspend fun supportsTts(): Boolean = supported && providerList.isNotEmpty()

    override suspend fun providers(): ApiResult<List<TtsProvider>> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(providerList)
    }

    override suspend fun voices(providerId: String?): ApiResult<List<TtsVoice>> {
        nextError?.let { return ApiResult.Failure(it) }
        val filtered = if (providerId == null) voiceList else voiceList.filter { it.providerId == providerId }
        return ApiResult.Success(filtered)
    }

    override suspend fun bookPreferences(bookId: BookId): ApiResult<TtsPreferences> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(preferences)
    }

    override suspend fun saveBookPreferences(
        bookId: BookId,
        providerId: String,
        voiceId: String,
        speed: Double,
    ): ApiResult<TtsPreferences> {
        nextError?.let { return ApiResult.Failure(it) }
        preferences = TtsPreferences(providerId, voiceId, speed, isBookOverride = true)
        return ApiResult.Success(preferences)
    }

    override suspend fun chapterText(fileId: FileId, chapterIndex: Int): ApiResult<TtsChapterText> {
        nextError?.let { return ApiResult.Failure(it) }
        val blocks = chapters[chapterIndex] ?: return ApiResult.Failure(ApiError.NotFound)
        return ApiResult.Success(TtsChapterText(chapterIndex, blocks))
    }

    override suspend fun previewVoice(providerId: String, voiceId: String): ApiResult<ByteArray> {
        nextError?.let { return ApiResult.Failure(it) }
        previewedVoices += providerId to voiceId
        return ApiResult.Success(SampleAudioBytes)
    }

    override suspend fun synthesizeCaptioned(
        text: String,
        providerId: String,
        voiceId: String,
        speed: Double,
        format: String,
    ): ApiResult<TtsCaptionedAudio> {
        (synthesizeError ?: nextError)?.let { return ApiResult.Failure(it) }
        synthesizedTexts += text
        val words = text.split(" ").mapIndexed { idx, w ->
            TtsWordTiming(w, idx * SampleWordDurationSec, (idx + 1) * SampleWordDurationSec)
        }
        return ApiResult.Success(TtsCaptionedAudio(SampleAudioBytes, format, words))
    }
}
