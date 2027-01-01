package app.tfdn.lirelle.feature.reader.tts

import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.feature.player.tts.LocalTtsEngine
import app.tfdn.lirelle.feature.player.tts.NoOpLocalTtsEngine
import app.tfdn.lirelle.feature.player.tts.TtsAudioEngine
import app.tfdn.lirelle.feature.player.tts.TtsController
import app.tfdn.lirelle.feature.player.tts.TtsServiceHost
import app.tfdn.lirelle.feature.player.tts.TtsSessionState
import app.tfdn.lirelle.feature.player.tts.TtsStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.feature.reader.ReaderHarness
import app.tfdn.lirelle.feature.reader.SampleToc
import app.tfdn.lirelle.feature.reader.bridge.FakeReaderEngine
import app.tfdn.lirelle.feature.reader.bridge.HostMessage
import app.tfdn.lirelle.feature.reader.bridge.PageBounds
import app.tfdn.lirelle.feature.reader.bridge.PageDirection
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import app.tfdn.lirelle.feature.reader.relocated
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderTtsTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `available when online with providers and hidden when offline or unsupported`() = runTest {
        val harness = harnessWithTts(this)
        val viewModel = harness.reading()
        runCurrent()

        assertThat(viewModel.state.value.tts.available).isTrue()

        harness.network.value = NetworkState(online = false, unmetered = false, localNetwork = false)
        runCurrent()
        assertThat(viewModel.state.value.tts.available).isFalse()

        harness.network.value = NetworkState(online = true, unmetered = true, localNetwork = true)
        runCurrent()
        assertThat(viewModel.state.value.tts.available).isTrue()
    }

    @Test
    fun `stays available offline when local tts engine is available`() = runTest {
        val harness = harnessWithTts(this, localEngine = AvailableLocalEngine)
        harness.ttsRepository.supported = false
        harness.network.value = NetworkState(online = false, unmetered = false, localNetwork = false)
        val viewModel = harness.reading()
        runCurrent()

        assertThat(viewModel.state.value.tts.available).isTrue()
    }

    @Test
    fun `hidden when neither server nor local tts is available`() = runTest {
        val harness = harnessWithTts(this, localEngine = NoOpLocalTtsEngine)
        harness.ttsRepository.supported = false
        val viewModel = harness.reading()
        runCurrent()

        assertThat(viewModel.state.value.tts.available).isFalse()
    }

    @Test
    fun `start from page queries webview then starts controller and sends TtsMark`() = runTest {
        val harness = harnessWithTts(this)
        val viewModel = harness.reading()
        runCurrent()

        viewModel.startTtsHere()
        runCurrent()

        val find = harness.engine.sent.filterIsInstance<HostMessage.TtsFind>().last()
        assertThat(find.cfi).isNull()

        harness.engine.emit(PageMessage.TtsFound(requestId = find.requestId, sectionIndex = 0, blockIndex = 0))
        runCurrent()

        val tts = viewModel.state.value.tts
        assertThat(tts.active).isTrue()
        assertThat(tts.following).isTrue()
        assertThat(tts.session?.status).isEqualTo(TtsStatus.Playing)

        val mark = harness.engine.sent.filterIsInstance<HostMessage.TtsMark>().last()
        assertThat(mark.sectionIndex).isEqualTo(0)
        assertThat(mark.blockIndex).isEqualTo(0)
        assertThat(mark.follow).isTrue()
        assertThat(mark.paused).isFalse()

        // Manual page turn detaches following; back-to-speech re-attaches it.
        harness.engine.emit(
            relocated(cfi = "epubcfi(/6/6!/4/10)", fraction = 0.4, moved = true),
        )
        runCurrent()
        assertThat(viewModel.state.value.tts.following).isFalse()

        viewModel.ttsBackToSpeech()
        runCurrent()
        assertThat(viewModel.state.value.tts.following).isTrue()
        val returnMark = harness.engine.sent.filterIsInstance<HostMessage.TtsMark>().last()
        assertThat(returnMark.follow).isTrue()

        viewModel.ttsStop()
        runCurrent()
        assertThat(viewModel.state.value.tts.active).isFalse()
        assertThat(harness.engine.sent.last()).isEqualTo(HostMessage.TtsClear)
    }

    @Test
    fun `read aloud from selection forwards selection cfi and clears selection`() = runTest {
        val harness = harnessWithTts(this)
        val viewModel = harness.reading()
        runCurrent()

        val selectionCfi = "epubcfi(/6/6!/4/2,/1:0,/1:12)"
        harness.engine.emit(
            PageMessage.Selection(
                cfi = selectionCfi,
                text = "Hello world.",
                truncated = false,
                sectionIndex = 0,
                bounds = PageBounds(0.1, 0.2, 0.8, 0.3),
                highlightIds = emptyList(),
                exactId = null,
            ),
        )
        runCurrent()

        viewModel.startTtsFromSelection()
        runCurrent()

        assertThat(viewModel.state.value.selection).isNull()
        val find = harness.engine.sent.filterIsInstance<HostMessage.TtsFind>().last()
        assertThat(find.cfi).isEqualTo(selectionCfi)
    }

    @Test
    fun `synthesis failure exposes non-blocking error and retry recovers`() = runTest {
        val harness = harnessWithTts(this)
        harness.ttsRepository.synthesizeError = ApiError.ServerUnreachable
        val viewModel = harness.reading()
        runCurrent()

        viewModel.startTtsHere()
        runCurrent()
        val find = harness.engine.sent.filterIsInstance<HostMessage.TtsFind>().last()
        harness.engine.emit(PageMessage.TtsFound(requestId = find.requestId, sectionIndex = 0, blockIndex = 0))
        runCurrent()

        assertThat(viewModel.state.value.tts.session?.status).isEqualTo(TtsStatus.Error)

        harness.ttsRepository.synthesizeError = null
        viewModel.ttsRetry()
        runCurrent()
        assertThat(viewModel.state.value.tts.session?.status).isEqualTo(TtsStatus.Playing)
    }

    @Test
    fun `active TTS session for file A does not attach to or send marks to file B of the same book`() = runTest {
        val harness = harnessWithTts(this)
        val fileA = harness.detail.files.first()
        val fileB = fileA.copy(id = FileId("99"), isPrimary = false)
        harness.detail = harness.detail.copy(files = listOf(fileA, fileB))

        val readerA = harness.reading(fileId = fileA.id)
        runCurrent()
        readerA.startTtsHere()
        runCurrent()
        val find = harness.engine.sent.filterIsInstance<HostMessage.TtsFind>().last()
        harness.engine.emit(PageMessage.TtsFound(requestId = find.requestId, sectionIndex = 0, blockIndex = 0))
        runCurrent()
        assertThat(readerA.state.value.tts.active).isTrue()

        // Open file B of the same book while file A's TTS session is still active.
        val engineB = FakeReaderEngine()
        val readerB = harness.viewModel(fileId = fileB.id)
        readerB.onEngine(engineB)
        engineB.emit(PageMessage.Ready)
        engineB.emit(
            PageMessage.Opened(
                SampleToc,
                PageDirection.Ltr,
                fixedLayout = false,
                title = null,
                emptyList(),
            ),
        )
        engineB.emit(relocated(fraction = 0.1, moved = false))
        runCurrent()

        assertThat(readerB.state.value.tts.session).isNull()
        assertThat(engineB.sent.filterIsInstance<HostMessage.TtsMark>()).isEmpty()
    }

    private fun harnessWithTts(
        scope: TestScope,
        localEngine: LocalTtsEngine = NoOpLocalTtsEngine,
    ): ReaderHarness {
        val harness = ReaderHarness(scope, temp.newFolder())
        harness.ttsRepository.supported = true
        val engine = StubAudioEngine()
        val host = object : TtsServiceHost {
            override fun update(state: TtsSessionState?) = Unit
        }
        val dispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        val parentJob = scope.backgroundScope.coroutineContext[kotlinx.coroutines.Job]
        harness.ttsController = TtsController(
            repository = harness.ttsRepository,
            engine = engine,
            serviceHost = host,
            scope = CoroutineScope(SupervisorJob(parentJob) + dispatcher),
            stopOtherPlayback = {},
            localEngine = localEngine,
            isOnline = { harness.network.value.online },
            localIoDispatcher = dispatcher,
        )
        return harness
    }

    private class StubAudioEngine : TtsAudioEngine {
        override fun play(
            audioBytes: ByteArray,
            format: String,
            startPositionSec: Double,
            onCompleted: () -> Unit,
            onError: () -> Unit,
        ) = Unit

        override fun playPreview(audioBytes: ByteArray, onDone: () -> Unit) = onDone()

        override fun pause() = Unit

        override fun resume() = Unit

        override fun stop() = Unit

        override fun currentPositionSec(): Double = 0.0

        override fun release() = Unit
    }

    private object AvailableLocalEngine : LocalTtsEngine {
        override suspend fun isAvailable(): Boolean = true

        override suspend fun voices(online: Boolean): List<TtsVoice> = emptyList()

        override fun speak(
            text: String,
            voiceId: String?,
            speed: Double,
            startOffset: Int,
            onWord: (charStart: Int, charEnd: Int) -> Unit,
            onCompleted: () -> Unit,
            onError: () -> Unit,
        ) = Unit

        override fun preview(voice: TtsVoice, sampleText: String, speed: Double, onDone: () -> Unit) = onDone()

        override fun pause() = Unit

        override fun resume(): Boolean = true

        override fun stop() = Unit

        override fun release() = Unit
    }
}
