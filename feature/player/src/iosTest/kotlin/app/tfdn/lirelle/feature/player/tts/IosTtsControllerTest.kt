package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.model.TtsCaptionedAudio
import app.tfdn.lirelle.core.library.model.TtsChapterBlock
import app.tfdn.lirelle.core.library.model.TtsChapterText
import app.tfdn.lirelle.core.library.model.TtsPreferences
import app.tfdn.lirelle.core.library.model.TtsProvider
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class IosTtsControllerTest {

    private val frVoice = TtsVoice(
        id = "com.apple.voice.enhanced.fr-FR.Thomas",
        name = "Thomas",
        shortName = "Thomas",
        language = "French",
        locale = "fr-FR",
        gender = "Male",
        providerId = IosTtsProviderId,
        providerName = "Enhanced",
    )

    private val enVoice = TtsVoice(
        id = "com.apple.voice.compact.en-US.Samantha",
        name = "Samantha",
        shortName = "Samantha",
        language = "English",
        locale = "en-US",
        gender = "Female",
        providerId = IosTtsProviderId,
        providerName = "Apple",
    )

    @Test
    fun mapSpeedToAvRateMapsDefaultAndBoundsAccurately() {
        val min = 0.0f
        val def = 0.5f
        val max = 1.0f

        assertClose(0.25f, mapSpeedToAvRate(0.5, min, def, max))
        assertClose(0.375f, mapSpeedToAvRate(0.75, min, def, max))
        assertClose(0.5f, mapSpeedToAvRate(1.0, min, def, max))
        assertClose(0.625f, mapSpeedToAvRate(1.5, min, def, max))
        assertClose(0.75f, mapSpeedToAvRate(2.0, min, def, max))
        assertClose(1.0f, mapSpeedToAvRate(3.0, min, def, max))
        // Clamping outside 0.5..3.0
        assertClose(0.25f, mapSpeedToAvRate(0.1, min, def, max))
        assertClose(1.0f, mapSpeedToAvRate(5.0, min, def, max))
    }

    @Test
    fun buildActiveWordComputesTokenIndexAndExtractsWord() {
        val text = "It was a dark, stormy night."
        val first = buildActiveWord(text, charStart = 0, charLength = 2)
        assertEquals(TtsActiveWord(index = 0, word = "It", startSec = 0.0, endSec = 0.0), first)

        val fourth = buildActiveWord(text, charStart = 9, charLength = 4)
        assertEquals(TtsActiveWord(index = 3, word = "dark", startSec = 0.0, endSec = 0.0), fourth)

        assertNull(buildActiveWord(text, charStart = -1, charLength = 2))
        assertNull(buildActiveWord(text, charStart = 0, charLength = 0))
        assertNull(buildActiveWord(text, charStart = text.length, charLength = 2))
    }

    @Test
    fun startSelectsDeviceLanguageVoiceStopsOtherPlaybackAndSpeaks() = runTest {
        val repo = FakeTtsRepository(
            chapters = mapOf(
                0 to listOf(
                    TtsChapterBlock(0, "Bonjour le monde."),
                    TtsChapterBlock(1, "Deuxième phrase."),
                ),
            ),
        )
        val engine = FakeIosSpeechEngine(voices = listOf(enVoice, frVoice), deviceLang = "fr")
        var otherStopped = 0
        val controller = newController(repo, engine) { otherStopped++ }

        controller.start(sampleRequest())
        runCurrent()

        assertEquals(1, otherStopped)
        assertTrue(engine.sessionActive)
        val state = assertNotNull(controller.state.value)
        assertEquals(TtsStatus.Playing, state.status)
        assertEquals(frVoice.id, state.voiceId)
        assertEquals("Thomas", state.voiceName)
        assertEquals("Bonjour le monde.", state.blockText)
        assertEquals(2, state.blockCount)
        assertEquals(1, engine.spoken.size)
        assertEquals("Bonjour le monde.", engine.spoken.last().text)
        assertEquals(frVoice.id, engine.spoken.last().voiceId)
        assertNotNull(engine.lastNowPlaying)
        assertEquals("Monte-Cristo", engine.lastNowPlaying?.title)

        // Word boundary callback updates activeWord
        engine.emitWord(charStart = 11, charLength = 5)
        assertEquals("monde", controller.state.value?.activeWord?.word)
        assertEquals(2, controller.state.value?.activeWord?.index)

        // Completing block 0 automatically advances to block 1
        engine.completeCurrent()
        runCurrent()
        assertEquals(1, controller.state.value?.blockIndex)
        assertEquals("Deuxième phrase.", engine.spoken.last().text)
    }

    @Test
    fun playPauseAndStaleSpeedChangeReSpeaksOnResume() = runTest {
        val repo = FakeTtsRepository(
            chapters = mapOf(0 to listOf(TtsChapterBlock(0, "Hello world."))),
        )
        val engine = FakeIosSpeechEngine(voices = listOf(enVoice), deviceLang = "en")
        val controller = newController(repo, engine)

        controller.start(sampleRequest())
        runCurrent()
        assertEquals(TtsStatus.Playing, controller.state.value?.status)

        // Pause
        controller.playPause()
        assertEquals(TtsStatus.Paused, controller.state.value?.status)
        assertEquals(1, engine.pauseCount)

        // Resume without changes continues directly
        controller.playPause()
        assertEquals(TtsStatus.Playing, controller.state.value?.status)
        assertEquals(1, engine.resumeCount)

        // Pause, change speed, then resume -> must re-speak with new rate
        controller.playPause()
        controller.setSpeed(1.5)
        assertEquals(1.5, controller.state.value?.speed)
        assertEquals(1, engine.spoken.size)

        controller.playPause()
        runCurrent()
        assertEquals(TtsStatus.Playing, controller.state.value?.status)
        assertEquals(2, engine.spoken.size)
        assertClose(mapSpeedToAvRate(1.5), engine.spoken.last().rate)
    }

    @Test
    fun voiceSelectionAndPreviewUpdateState() = runTest {
        val repo = FakeTtsRepository(
            chapters = mapOf(0 to listOf(TtsChapterBlock(0, "Chapter one."))),
        )
        val engine = FakeIosSpeechEngine(voices = listOf(enVoice, frVoice), deviceLang = "en")
        val controller = newController(repo, engine)

        controller.start(sampleRequest())
        runCurrent()
        assertEquals(enVoice.id, controller.state.value?.voiceId)

        controller.previewVoice(frVoice)
        assertEquals(frVoice.id, controller.state.value?.previewingVoiceId)
        engine.completePreview()
        assertNull(controller.state.value?.previewingVoiceId)

        controller.selectVoice(frVoice)
        runCurrent()
        assertEquals(frVoice.id, controller.state.value?.voiceId)
        assertEquals("Thomas", controller.state.value?.voiceName)
        assertEquals(frVoice.id, engine.spoken.last().voiceId)
    }

    @Test
    fun nextAndPreviousBlockCrossChaptersAndStopAtEnd() = runTest {
        val repo = FakeTtsRepository(
            chapters = mapOf(
                0 to listOf(TtsChapterBlock(0, "C0B0"), TtsChapterBlock(1, "C0B1")),
                1 to emptyList(),
                2 to listOf(TtsChapterBlock(0, "C2B0")),
            ),
        )
        val engine = FakeIosSpeechEngine(voices = listOf(enVoice), deviceLang = "en")
        val controller = newController(repo, engine)

        controller.start(sampleRequest())
        runCurrent()
        assertEquals(0, controller.state.value?.chapterIndex)
        assertEquals(0, controller.state.value?.blockIndex)

        controller.nextBlock()
        runCurrent()
        assertEquals(0, controller.state.value?.chapterIndex)
        assertEquals(1, controller.state.value?.blockIndex)

        // Skips empty chapter 1 -> lands on chapter 2 block 0
        controller.nextBlock()
        runCurrent()
        assertEquals(2, controller.state.value?.chapterIndex)
        assertEquals(0, controller.state.value?.blockIndex)
        assertEquals("C2B0", engine.spoken.last().text)

        // Advancing past last chapter (NotFound) stops session cleanly
        controller.nextBlock()
        runCurrent()
        assertNull(controller.state.value)
        assertFalse(engine.sessionActive)
    }

    @Test
    fun previousBlockMovesBackInsideChapterAndPreviousChapter() = runTest {
        val repo = FakeTtsRepository(
            chapters = mapOf(
                0 to listOf(TtsChapterBlock(0, "C0B0"), TtsChapterBlock(1, "C0B1")),
                1 to listOf(TtsChapterBlock(0, "C1B0")),
            ),
        )
        val engine = FakeIosSpeechEngine(voices = listOf(enVoice), deviceLang = "en")
        val controller = newController(repo, engine)

        controller.start(sampleRequest(chapterIndex = 1, blockIndex = 0))
        runCurrent()
        assertEquals(1, controller.state.value?.chapterIndex)

        controller.previousBlock()
        runCurrent()
        assertEquals(0, controller.state.value?.chapterIndex)
        assertEquals(1, controller.state.value?.blockIndex)

        controller.previousBlock()
        runCurrent()
        assertEquals(0, controller.state.value?.chapterIndex)
        assertEquals(0, controller.state.value?.blockIndex)
    }

    @Test
    fun stopAndReleaseDeactivateSessionAndClearState() = runTest {
        val repo = FakeTtsRepository(
            chapters = mapOf(0 to listOf(TtsChapterBlock(0, "Hello."))),
        )
        val engine = FakeIosSpeechEngine(voices = listOf(enVoice), deviceLang = "en")
        val controller = newController(repo, engine)

        controller.start(sampleRequest())
        runCurrent()
        assertNotNull(controller.state.value)
        assertTrue(engine.sessionActive)

        controller.stop()
        assertNull(controller.state.value)
        assertFalse(engine.sessionActive)

        controller.release()
        assertTrue(engine.released)
    }

    private fun TestScope.newController(
        repo: TtsRepository,
        engine: IosSpeechEngine,
        stopOtherPlayback: () -> Unit = {},
    ): IosTtsController {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val parentJob = backgroundScope.coroutineContext[kotlinx.coroutines.Job]
        return IosTtsController(
            repository = repo,
            engine = engine,
            scope = CoroutineScope(SupervisorJob(parentJob) + dispatcher),
            stopOtherPlayback = stopOtherPlayback,
        )
    }

    private fun sampleRequest(chapterIndex: Int = 0, blockIndex: Int = 0) = TtsStartRequest(
        bookId = BookId("1"),
        fileId = FileId("10"),
        title = "Monte-Cristo",
        coverUrl = null,
        chapterIndex = chapterIndex,
        blockIndex = blockIndex,
    )

    private fun assertClose(expected: Float, actual: Float, tolerance: Float = 0.001f) {
        assertTrue(
            abs(expected - actual) <= tolerance,
            "Expected $expected ± $tolerance but was $actual",
        )
    }

    private data class SpokenCall(
        val text: String,
        val voiceId: String?,
        val rate: Float,
        val pitch: Float,
    )

    private class FakeIosSpeechEngine(
        private val voices: List<TtsVoice>,
        private val deviceLang: String,
    ) : IosSpeechEngine {
        val spoken = mutableListOf<SpokenCall>()
        var pauseCount = 0
        var resumeCount = 0
        var stopCount = 0
        var sessionActive = false
        var released = false
        var lastNowPlaying: NowPlayingMetadata? = null

        private var onWordCb: ((Int, Int) -> Unit)? = null
        private var onCompletedCb: (() -> Unit)? = null
        private var onPreviewDoneCb: (() -> Unit)? = null

        override fun availableVoices(): List<TtsVoice> = voices

        override fun deviceLanguageCode(): String = deviceLang

        override fun speak(request: IosSpeechRequest, callbacks: IosSpeechCallbacks) {
            spoken += SpokenCall(request.text, request.voiceId, request.rate, request.pitch)
            onWordCb = callbacks.onWord
            onCompletedCb = callbacks.onCompleted
        }

        override fun speakPreview(request: IosSpeechRequest, onDone: () -> Unit) {
            onPreviewDoneCb = onDone
        }

        override fun stopPreview() {
            onPreviewDoneCb = null
        }

        override fun pause() {
            pauseCount++
        }

        override fun resume() {
            resumeCount++
        }

        override fun stop() {
            stopCount++
            onWordCb = null
            onCompletedCb = null
        }

        override fun activateSession(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers) {
            sessionActive = true
        }

        override fun updateNowPlaying(metadata: NowPlayingMetadata) {
            lastNowPlaying = metadata
        }

        override fun deactivateSession() {
            sessionActive = false
            lastNowPlaying = null
        }

        override fun release() {
            released = true
        }

        fun emitWord(charStart: Int, charLength: Int) {
            onWordCb?.invoke(charStart, charLength)
        }

        fun completeCurrent() {
            onCompletedCb?.invoke()
        }

        fun completePreview() {
            onPreviewDoneCb?.invoke()
        }
    }

    private class FakeTtsRepository(
        private val chapters: Map<Int, List<TtsChapterBlock>>,
    ) : TtsRepository {
        override suspend fun supportsTts(): Boolean = true

        override suspend fun providers(): ApiResult<List<TtsProvider>> = ApiResult.Success(emptyList())

        override suspend fun voices(providerId: String?): ApiResult<List<TtsVoice>> = ApiResult.Success(emptyList())

        override suspend fun bookPreferences(bookId: BookId): ApiResult<TtsPreferences> =
            ApiResult.Failure(ApiError.NotFound)

        override suspend fun saveBookPreferences(
            bookId: BookId,
            providerId: String,
            voiceId: String,
            speed: Double,
        ): ApiResult<TtsPreferences> = ApiResult.Failure(ApiError.Unexpected)

        override suspend fun chapterText(fileId: FileId, chapterIndex: Int): ApiResult<TtsChapterText> {
            val blocks = chapters[chapterIndex] ?: return ApiResult.Failure(ApiError.NotFound)
            return ApiResult.Success(TtsChapterText(chapterIndex = chapterIndex, blocks = blocks))
        }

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
}
