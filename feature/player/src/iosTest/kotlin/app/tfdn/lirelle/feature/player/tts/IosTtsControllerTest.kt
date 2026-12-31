package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.TtsChapterBlock
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.testing.FakeTtsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import platform.AVFAudio.AVSpeechUtterance
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSArray
import platform.Foundation.NSFileManager
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.arrayWithObject
import platform.MediaPlayer.MPMediaItemPropertyArtwork
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.memcpy

@OptIn(ExperimentalCoroutinesApi::class)
class IosTtsControllerTest {

    @Test
    fun startSynthesizesBlockPrefetchesNextAndAdvancesAcrossChapters() = runTest {
        val repo = FakeTtsRepository()
        repo.chapters[1] = listOf(TtsChapterBlock(0, "Chapter two opening."))
        val engine = FakeAudioEngine()
        val host = FakeServiceHost()
        var otherStopped = 0
        val controller = newController(repo, engine, host) { otherStopped++ }

        controller.start(sampleRequest())
        runCurrent()

        assertEquals(1, otherStopped)
        val state = assertNotNull(controller.state.value)
        assertEquals(TtsStatus.Playing, state.status)
        assertEquals(0, state.chapterIndex)
        assertEquals(0, state.blockIndex)
        assertTrue(state.voiceId in setOf("ff_siwis", "af_heart"))
        assertEquals(state.copy(activeWord = null), host.lastState)
        assertEquals(
            listOf("First paragraph of the chapter.", "Second paragraph of the chapter."),
            repo.synthesizedTexts,
        )

        // Complete block 0 -> plays block 1 from cache without re-synthesizing.
        engine.onCompleted?.invoke()
        runCurrent()
        assertEquals(1, controller.state.value?.blockIndex)
        assertEquals(2, repo.synthesizedTexts.size)

        // Complete block 1 -> advances to chapter 1 block 0.
        engine.onCompleted?.invoke()
        runCurrent()
        assertEquals(1, controller.state.value?.chapterIndex)
        assertEquals(0, controller.state.value?.blockIndex)

        controller.stop()
        assertNull(controller.state.value)
        assertNull(host.lastState)
    }

    @Test
    fun playPauseSelectVoiceAndSpeedSaveBookPreferences() = runTest {
        val repo = FakeTtsRepository()
        val engine = FakeAudioEngine()
        val host = FakeServiceHost()
        val controller = newController(repo, engine, host)

        controller.start(sampleRequest())
        runCurrent()
        assertEquals(TtsStatus.Playing, controller.state.value?.status)

        // Pause -> change voice -> resume re-synthesizes with new voice.
        controller.playPause()
        assertEquals(TtsStatus.Paused, controller.state.value?.status)
        assertTrue(engine.paused)

        controller.selectVoice(repo.voiceList[1])
        runCurrent()
        assertEquals("af_heart", controller.state.value?.voiceId)
        assertEquals("af_heart", repo.preferences.voiceId)
        assertEquals(1, engine.playCalls)

        controller.playPause()
        runCurrent()
        assertEquals(TtsStatus.Playing, controller.state.value?.status)
        assertEquals(2, engine.playCalls)

        // Speed change while playing saves preference and re-synthesizes.
        controller.setSpeed(1.5)
        runCurrent()
        assertEquals(1.5, controller.state.value?.speed)
        assertEquals(1.5, repo.preferences.speed)
        assertEquals(3, engine.playCalls)

        // External pause (e.g. phone call / headphone unplug) transitions state to Paused.
        engine.triggerExternalPause()
        assertEquals(TtsStatus.Paused, controller.state.value?.status)

        controller.release()
        assertNull(controller.state.value)
        assertTrue(engine.released)
    }

    @Test
    fun synthesisFailureSurfacesErrorAndRecoversOnRetry() = runTest {
        val repo = FakeTtsRepository()
        repo.synthesizeError = ApiError.ServerUnreachable
        val engine = FakeAudioEngine()
        val host = FakeServiceHost()
        val controller = newController(repo, engine, host)

        controller.start(sampleRequest())
        runCurrent()
        assertEquals(TtsStatus.Error, controller.state.value?.status)

        repo.synthesizeError = null
        controller.retry()
        runCurrent()
        assertEquals(TtsStatus.Playing, controller.state.value?.status)

        controller.stop()
    }

    @Test
    fun previewVoicePlaysAndClearsPreviewingId() = runTest {
        val repo = FakeTtsRepository()
        val engine = FakeAudioEngine()
        val controller = newController(repo, engine, FakeServiceHost())

        controller.start(sampleRequest())
        runCurrent()

        controller.previewVoice(repo.voiceList[1])
        runCurrent()
        assertEquals(listOf("kokoro" to "af_heart"), repo.previewedVoices)
        assertNull(controller.state.value?.previewingVoiceId)

        controller.stop()
    }

    @Test
    fun iosTtsAudioEngineWritesTempFileStopsAndCleansUpOnRelease() = runTest {
        val tempDir = NSTemporaryDirectory().trimEnd('/') + "/lirelle-tts-test-${NSUUID.UUID().UUIDString}"
        val parentJob = backgroundScope.coroutineContext[kotlinx.coroutines.Job]
        val scope = CoroutineScope(SupervisorJob(parentJob) + UnconfinedTestDispatcher(testScheduler))
        val engine = IosTtsAudioEngine(scope = scope, tempDirPath = tempDir)
        val fm = NSFileManager.defaultManager

        engine.play(
            audioBytes = byteArrayOf(0x49, 0x44, 0x33, 0x03),
            format = "mp3",
            onCompleted = {},
            onError = {},
        )
        val clipPath = assertNotNull(engine.currentClipFilePath)
        assertTrue(clipPath.endsWith("/tts_current.mp3"))
        assertTrue(fm.fileExistsAtPath(clipPath))

        engine.stop()
        assertEquals(0.0, engine.currentPositionSec())

        engine.release()
        assertFalse(fm.fileExistsAtPath(clipPath))
        assertFalse(fm.fileExistsAtPath(tempDir))
    }

    @Test
    fun sanitizeExtensionStripsUnsafeCharactersAndFallsBackToMp3() {
        assertEquals("mp3", sanitizeExtension("mp3"))
        assertEquals("wav", sanitizeExtension(".WAV"))
        assertEquals("opus", sanitizeExtension("audio/opus").takeLast(4))
        assertEquals("mp3", sanitizeExtension(""))
        assertEquals("mp3", sanitizeExtension("///"))
    }

    private fun TestScope.newController(
        repo: FakeTtsRepository,
        engine: TtsAudioEngine,
        host: TtsServiceHost,
        stopOtherPlayback: () -> Unit = {},
    ): TtsController {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val parentJob = backgroundScope.coroutineContext[kotlinx.coroutines.Job]
        return TtsController(
            repository = repo,
            engine = engine,
            serviceHost = host,
            scope = CoroutineScope(SupervisorJob(parentJob) + dispatcher),
            stopOtherPlayback = stopOtherPlayback,
        )
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun speechDelegateRespondsToAllRequiredObjcSelectors() {
        val delegate = SpeechDelegate(
            onStart = {},
            onRange = { _, _, _ -> },
            onFinish = {},
            onCancel = {},
        )
        val selectors = listOf(
            "speechSynthesizer:didStartSpeechUtterance:",
            "speechSynthesizer:willSpeakRangeOfSpeechString:utterance:",
            "speechSynthesizer:willSpeakMarker:utterance:",
            "speechSynthesizer:didFinishSpeechUtterance:",
            "speechSynthesizer:didCancelSpeechUtterance:",
        )
        for (selector in selectors) {
            assertTrue(
                delegate.respondsToSelector(NSSelectorFromString(selector)),
                "Missing Objective-C selector: $selector",
            )
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun sameUtteranceMatchesAcrossObjcRoundTrip() {
        val original = AVSpeechUtterance(string = "Bonjour le monde")
        val roundTripped = NSArray.arrayWithObject(original)[0] as AVSpeechUtterance
        val distinct = AVSpeechUtterance(string = "Bonjour le monde")
        assertTrue(sameUtterance(original, roundTripped))
        assertFalse(sameUtterance(original, distinct))
        assertFalse(sameUtterance(original, null))
        assertFalse(sameUtterance(null, original))
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun iosTtsServiceHostPublishesArtworkAndClearsOnStop() = runTest {
        val image = UIGraphicsImageRenderer(size = CGSizeMake(1.0, 1.0)).imageWithActions {}
        val pngData = assertNotNull(UIImagePNGRepresentation(image))
        val pngBytes = ByteArray(pngData.length.toInt()).apply {
            usePinned { pinned -> memcpy(pinned.addressOf(0), pngData.bytes, pngData.length) }
        }
        val parentJob = backgroundScope.coroutineContext[kotlinx.coroutines.Job]
        val scope = CoroutineScope(SupervisorJob(parentJob) + UnconfinedTestDispatcher(testScheduler))
        var fetchCount = 0
        val host = IosTtsServiceHost(
            scope = scope,
            fetchArtwork = { _, _ ->
                fetchCount++
                pngBytes
            },
        )
        val center = MPNowPlayingInfoCenter.defaultCenter()
        val state = TtsSessionState(
            bookId = BookId("1"),
            fileId = FileId("10"),
            title = "Monte-Cristo",
            coverUrl = "https://books.example/cover.jpg",
            chapterIndex = 0,
            blockIndex = 0,
            blockCount = 2,
            blockText = "Bonjour.",
            status = TtsStatus.Playing,
            voiceName = "Thomas",
        )

        host.update(state)
        runCurrent()
        assertEquals(1, fetchCount)
        assertNotNull(center.nowPlayingInfo?.get(MPMediaItemPropertyArtwork))

        host.update(state.copy(blockIndex = 1))
        runCurrent()
        assertEquals(1, fetchCount)
        assertNotNull(center.nowPlayingInfo?.get(MPMediaItemPropertyArtwork))

        host.update(null)
        assertNull(center.nowPlayingInfo)
    }

    private fun sampleRequest(chapterIndex: Int = 0, blockIndex: Int = 0) = TtsStartRequest(
        bookId = BookId("1"),
        fileId = FileId("10"),
        title = "Monte-Cristo",
        coverUrl = null,
        chapterIndex = chapterIndex,
        blockIndex = blockIndex,
    )

    private class FakeAudioEngine : TtsAudioEngine {
        var playCalls = 0
        var paused = false
        var stopped = false
        var released = false
        var positionSec = 0.0
        var onCompleted: (() -> Unit)? = null
        var onError: (() -> Unit)? = null
        private var onExternalPause: (() -> Unit)? = null

        override fun setOnExternalPause(listener: (() -> Unit)?) {
            onExternalPause = listener
        }

        override fun play(
            audioBytes: ByteArray,
            format: String,
            startPositionSec: Double,
            onCompleted: () -> Unit,
            onError: () -> Unit,
        ) {
            playCalls++
            paused = false
            stopped = false
            this.onCompleted = onCompleted
            this.onError = onError
        }

        override fun playPreview(audioBytes: ByteArray, onDone: () -> Unit) = onDone()

        override fun pause() {
            paused = true
        }

        override fun resume() {
            paused = false
        }

        override fun stop() {
            stopped = true
            onCompleted = null
            onError = null
        }

        override fun currentPositionSec(): Double = positionSec

        override fun release() {
            released = true
        }

        fun triggerExternalPause() {
            paused = true
            onExternalPause?.invoke()
        }
    }

    private class FakeServiceHost : TtsServiceHost {
        var lastState: TtsSessionState? = null

        override fun update(state: TtsSessionState?) {
            lastState = state
        }
    }
}
