package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.TtsChapterBlock
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.testing.FakeTtsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TtsControllerTest {

    private class FakeAudioEngine : TtsAudioEngine {
        var playCalls = 0
        var paused = false
        var stopped = false
        var positionSec = 0.0
        var onCompleted: (() -> Unit)? = null
        var onError: (() -> Unit)? = null

        override fun play(audioBytes: ByteArray, format: String, onCompleted: () -> Unit, onError: () -> Unit) {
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
        }

        override fun currentPositionSec(): Double = positionSec

        override fun release() = Unit
    }

    private class FakeServiceHost : TtsServiceHost {
        var lastState: TtsSessionState? = null

        override fun update(state: TtsSessionState?) {
            lastState = state
        }
    }

    @Test
    fun `start synthesizes first block, prefetches next, and advances across chapters`() = runTest {
        val repo = FakeTtsRepository()
        repo.chapters[1] = listOf(TtsChapterBlock(0, "Chapter two opening."))
        val engine = FakeAudioEngine()
        val host = FakeServiceHost()
        var otherStopped = 0
        val testScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val controller = TtsController(repo, engine, host, testScope) { otherStopped++ }

        controller.start(
            TtsStartRequest(BookId("1"), FileId("10"), "Monte-Cristo", null, chapterIndex = 0, blockIndex = 0),
        )
        runCurrent()

        assertThat(otherStopped).isEqualTo(1)
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Playing)
        assertThat(controller.state.value?.blockIndex).isEqualTo(0)
        // Block 0 played and Block 1 prefetched.
        assertThat(repo.synthesizedTexts).containsExactly(
            "First paragraph of the chapter.",
            "Second paragraph of the chapter.",
        ).inOrder()

        // Complete block 0 -> plays block 1 from cache without re-synthesizing.
        engine.onCompleted?.invoke()
        runCurrent()
        assertThat(controller.state.value?.blockIndex).isEqualTo(1)
        assertThat(repo.synthesizedTexts).hasSize(2)

        // Complete block 1 -> advances to chapter 1 block 0.
        engine.onCompleted?.invoke()
        runCurrent()
        assertThat(controller.state.value?.chapterIndex).isEqualTo(1)
        assertThat(controller.state.value?.blockIndex).isEqualTo(0)

        controller.stop()
        assertThat(controller.state.value).isNull()
        assertThat(host.lastState).isNull()
    }

    @Test
    fun `surfaces error when Kokoro synthesis fails and recovers on retry`() = runTest {
        val repo = FakeTtsRepository()
        repo.synthesizeError = ApiError.ServerUnreachable
        val engine = FakeAudioEngine()
        val host = FakeServiceHost()
        val testScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val controller = TtsController(repo, engine, host, testScope) {}

        controller.start(
            TtsStartRequest(BookId("1"), FileId("10"), "Monte-Cristo", null, chapterIndex = 0, blockIndex = 0),
        )
        runCurrent()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Error)

        repo.synthesizeError = null
        controller.retry()
        runCurrent()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Playing)

        controller.stop()
    }

    @Test
    fun `playPause toggles cleanly and selectVoice saves preference`() = runTest {
        val repo = FakeTtsRepository()
        val engine = FakeAudioEngine()
        val testScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val controller = TtsController(repo, engine, FakeServiceHost(), testScope) {}

        controller.start(
            TtsStartRequest(BookId("1"), FileId("10"), "Monte-Cristo", null, chapterIndex = 0, blockIndex = 0),
        )
        runCurrent()

        controller.playPause()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Paused)
        assertThat(engine.paused).isTrue()

        controller.selectVoice(repo.voiceList[1])
        runCurrent()
        assertThat(controller.state.value?.voiceId).isEqualTo("af_heart")
        assertThat(repo.preferences.voiceId).isEqualTo("af_heart")

        controller.stop()
    }
}
