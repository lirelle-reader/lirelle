package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.TtsChapterBlock
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.reader.cache.CacheState
import app.tfdn.lirelle.core.reader.cache.CachedBookKey
import app.tfdn.lirelle.core.reader.cache.ReaderCache
import app.tfdn.lirelle.core.reader.settings.ReaderSettings
import app.tfdn.lirelle.core.testing.FakeTtsRepository
import app.tfdn.lirelle.core.testing.InMemoryReaderSettingsStore
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Path
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class TtsControllerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private class FakeAudioEngine : TtsAudioEngine {
        var playCalls = 0
        var paused = false
        var stopped = false
        var positionSec = 0.0
        var lastStartPositionSec = 0.0
        var onCompleted: (() -> Unit)? = null
        var onError: (() -> Unit)? = null

        override fun play(
            audioBytes: ByteArray,
            format: String,
            startPositionSec: Double,
            onCompleted: () -> Unit,
            onError: () -> Unit,
        ) {
            playCalls++
            lastStartPositionSec = startPositionSec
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

    private class TrackingReaderCache : ReaderCache {
        val held = mutableListOf<CachedBookKey>()
        val released = mutableListOf<CachedBookKey>()

        override fun open(bookId: BookId, key: CachedBookKey, audioless: Boolean): Flow<CacheState> = emptyFlow()

        override fun hold(key: CachedBookKey) {
            held += key
        }

        override fun release(key: CachedBookKey) {
            released += key
        }

        override suspend fun discard(key: CachedBookKey) = Unit

        override fun cached(key: CachedBookKey): Path? = null
    }

    private fun writeTestEpub(
        language: String = "fr-FR",
        chapters: List<Pair<String, String>> = listOf(
            "ch1.xhtml" to "<html><body><p>Premier paragraphe.</p><p>Deuxième<br/>paragraphe.</p></body></html>",
            "div1.xhtml" to "<html><body><img src='sep.png'/></body></html>",
            "div2.xhtml" to "<html><body></body></html>",
            "ch2.xhtml" to "<html><body><p>Chapitre deux.</p></body></html>",
        ),
    ): Path {
        val file = File(folder.newFolder(), "book.epub")
        val manifest = chapters.mapIndexed { idx, (name, _) ->
            """<item id="s$idx" href="$name" media-type="application/xhtml+xml"/>"""
        }.joinToString("\n")
        val spine = chapters.indices.joinToString("\n") { """<itemref idref="s$it"/>""" }
        val opf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:language>$language</dc:language>
              </metadata>
              <manifest>$manifest</manifest>
              <spine>$spine</spine>
            </package>
        """.trimIndent()
        val container = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
            </container>
        """.trimIndent()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("mimetype"))
            zip.write("application/epub+zip".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write(container.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zip.write(opf.toByteArray())
            zip.closeEntry()
            chapters.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry("OEBPS/$name"))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return file.toOkioPath()
    }

    @Test
    fun `start synthesizes first block, prefetches next, and advances across chapters`() = runTest {
        val repo = FakeTtsRepository()
        repo.chapters[1] = listOf(TtsChapterBlock(0, "Chapter two opening."))
        val engine = FakeAudioEngine()
        val host = FakeServiceHost()
        var otherStopped = 0
        val testScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val controller = TtsController(repo, engine, host, testScope, stopOtherPlayback = { otherStopped++ })

        controller.start(
            TtsStartRequest(BookId("1"), FileId("10"), "Monte-Cristo", null, chapterIndex = 0, blockIndex = 0),
        )
        runCurrent()

        assertThat(otherStopped).isEqualTo(1)
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Playing)
        assertThat(controller.state.value?.blockIndex).isEqualTo(0)
        assertThat(repo.synthesizedTexts).containsExactly(
            "First paragraph of the chapter.",
            "Second paragraph of the chapter.",
        ).inOrder()

        engine.onCompleted?.invoke()
        runCurrent()
        assertThat(controller.state.value?.blockIndex).isEqualTo(1)
        assertThat(repo.synthesizedTexts).hasSize(2)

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
        val controller = TtsController(repo, engine, host, testScope, stopOtherPlayback = {})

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
        val controller = TtsController(repo, engine, FakeServiceHost(), testScope, stopOtherPlayback = {})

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

    @Test
    fun `uses local engine automatically when server lacks TTS, offline, or user prefers local`() = runTest {
        val epub = writeTestEpub()
        val key = CachedBookKey(FileId("10"), "v1")
        val cache = TrackingReaderCache()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)

        // 1) Server without Kokoro / locked routes
        val local1 = FakeLocalTtsEngine()
        val c1 = TtsController(
            repository = FakeTtsRepository(supported = false),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = local1,
            settingsStore = InMemoryReaderSettingsStore(),
            readerCache = cache,
            localIoDispatcher = dispatcher,
        )
        c1.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub, cacheKey = key))
        runCurrent()
        assertThat(c1.state.value?.source).isEqualTo(TtsSource.Local)
        assertThat(c1.state.value?.serverAvailable).isFalse()
        assertThat(c1.state.value?.localAvailable).isTrue()
        assertThat(c1.state.value?.voiceId).isEqualTo("local-fr")
        assertThat(cache.held).containsExactly(key)
        c1.stop()
        assertThat(cache.released).containsExactly(key)

        // 2) Offline on server with Kokoro
        val c2 = TtsController(
            repository = FakeTtsRepository(supported = true),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = FakeLocalTtsEngine(),
            settingsStore = InMemoryReaderSettingsStore(),
            isOnline = { false },
            localIoDispatcher = dispatcher,
        )
        c2.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        runCurrent()
        assertThat(c2.state.value?.source).isEqualTo(TtsSource.Local)
        c2.stop()

        // 3) User prefers device voice even on online BookOrbit with Kokoro
        val c3 = TtsController(
            repository = FakeTtsRepository(supported = true),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = FakeLocalTtsEngine(),
            settingsStore = InMemoryReaderSettingsStore(ReaderSettings(ttsPreferLocal = true)),
            localIoDispatcher = dispatcher,
        )
        c3.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        runCurrent()
        assertThat(c3.state.value?.source).isEqualTo(TtsSource.Local)
        assertThat(c3.state.value?.serverAvailable).isTrue()
        c3.stop()
    }

    @Test
    fun `server error fallback switches to local without overwriting preference, while sheet toggle persists`() =
        runTest {
            val epub = writeTestEpub()
            val repo = FakeTtsRepository(supported = true).apply { synthesizeError = ApiError.ServerUnreachable }
            val store = InMemoryReaderSettingsStore(ReaderSettings(ttsPreferLocal = false))
            val local = FakeLocalTtsEngine()
            val dispatcher = UnconfinedTestDispatcher(testScheduler)
            val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
            val controller = TtsController(
                repository = repo,
                engine = FakeAudioEngine(),
                serviceHost = FakeServiceHost(),
                scope = testScope,
                stopOtherPlayback = {},
                localEngine = local,
                settingsStore = store,
                localIoDispatcher = dispatcher,
            )

            controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 1, epubPath = epub))
            runCurrent()
            assertThat(controller.state.value?.source).isEqualTo(TtsSource.Server)
            assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Error)

            controller.switchSource(TtsSource.Local, persist = false)
            runCurrent()
            assertThat(controller.state.value?.source).isEqualTo(TtsSource.Local)
            assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Playing)
            assertThat(controller.state.value?.blockIndex).isEqualTo(1)
            assertThat(store.current.ttsPreferLocal).isFalse()

            controller.switchSource(TtsSource.Server, persist = true)
            runCurrent()
            assertThat(store.current.ttsPreferLocal).isFalse()

            controller.switchSource(TtsSource.Local, persist = true)
            runCurrent()
            assertThat(store.current.ttsPreferLocal).isTrue()
            controller.stop()
        }

    @Test
    fun `local playback skips empty divider chapters, tracks words, and persists voice per language`() = runTest {
        val epub = writeTestEpub(language = "fr-FR")
        val store = InMemoryReaderSettingsStore()
        val local = FakeLocalTtsEngine()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val controller = TtsController(
            repository = FakeTtsRepository(supported = false),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = local,
            settingsStore = store,
            localIoDispatcher = dispatcher,
        )

        controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        runCurrent()
        assertThat(local.lastSpokenText).isEqualTo("Premier paragraphe.")

        // Word offset tracking
        local.onWord?.invoke(8, 18)
        assertThat(controller.state.value?.activeWord?.word).isEqualTo("paragraphe")

        // Advance to block 1 (<br/> collapsed to single space)
        local.onCompleted?.invoke()
        runCurrent()
        assertThat(local.lastSpokenText).isEqualTo("Deuxième paragraphe.")

        // Complete block 1 -> skips div1 (index 1) and div2 (index 2) to reach ch2 (index 3)
        local.onCompleted?.invoke()
        runCurrent()
        assertThat(controller.state.value?.chapterIndex).isEqualTo(3)
        assertThat(local.lastSpokenText).isEqualTo("Chapitre deux.")

        // Previous block from ch2[0] -> skips empty dividers back to ch1[1]
        controller.previousBlock()
        runCurrent()
        assertThat(controller.state.value?.chapterIndex).isEqualTo(0)
        assertThat(controller.state.value?.blockIndex).isEqualTo(1)

        // Voice & speed persistence
        val englishVoice = local.voiceList[1]
        controller.selectVoice(englishVoice)
        controller.setSpeed(1.5)
        controller.previewVoice(englishVoice)
        runCurrent()
        assertThat(store.current.localTtsVoicesByLanguage["en"]).isEqualTo("local-en")
        assertThat(store.current.localTtsSpeed).isEqualTo(1.5)
        assertThat(local.previewedVoices).containsExactly("local-en")

        controller.stop()
    }

    @Test
    fun `changing speed voice or source preserves position within the current paragraph`() = runTest {
        val epub = writeTestEpub(language = "fr-FR")
        val repo = FakeTtsRepository(supported = true)
        val audioEngine = FakeAudioEngine()
        val local = FakeLocalTtsEngine()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val controller = TtsController(
            repository = repo,
            engine = audioEngine,
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = local,
            settingsStore = InMemoryReaderSettingsStore(ReaderSettings(ttsPreferLocal = true)),
            localIoDispatcher = dispatcher,
        )

        controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        runCurrent()
        assertThat(local.lastStartOffset).isEqualTo(0)

        // Advance to "paragraphe" (index 1, offset 8)
        local.onWord?.invoke(8, 18)
        assertThat(controller.state.value?.activeWord?.index).isEqualTo(1)

        // Changing speed keeps char offset 8
        controller.setSpeed(1.5)
        runCurrent()
        assertThat(local.lastStartOffset).isEqualTo(8)

        // Changing voice keeps char offset 8
        controller.selectVoice(local.voiceList[1])
        runCurrent()
        assertThat(local.lastStartOffset).isEqualTo(8)

        // Switching Local -> Server seeks server audio to word index 1's timestamp (0.3s in FakeTtsRepository)
        controller.switchSource(TtsSource.Server, persist = false)
        runCurrent()
        assertThat(controller.state.value?.source).isEqualTo(TtsSource.Server)
        assertThat(audioEngine.lastStartPositionSec).isWithin(0.001).of(0.3)

        // Changing speed on Server also preserves word index 1's timestamp
        controller.setSpeed(1.25)
        runCurrent()
        assertThat(audioEngine.lastStartPositionSec).isWithin(0.001).of(0.3)

        // Moving to next block resets start position to 0
        controller.nextBlock()
        runCurrent()
        assertThat(audioEngine.lastStartPositionSec).isEqualTo(0.0)

        // Switching back to Local on new block starts at offset 0
        controller.switchSource(TtsSource.Local, persist = false)
        runCurrent()
        assertThat(local.lastStartOffset).isEqualTo(0)

        controller.stop()
    }

    @Test
    fun `previousBlock surfaces error when previous chapter fails to load`() = runTest {
        val repo = FakeTtsRepository(supported = true)
        repo.chapters[1] = listOf(TtsChapterBlock(0, "Chapter two opening."))
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val controller = TtsController(
            repository = repo,
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = FakeLocalTtsEngine(available = false),
            localIoDispatcher = dispatcher,
        )

        controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Book", null, 1, 0))
        runCurrent()
        assertThat(controller.state.value?.chapterIndex).isEqualTo(1)

        repo.nextError = ApiError.ServerUnreachable
        controller.previousBlock()
        runCurrent()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Error)
        assertThat(controller.state.value?.chapterIndex).isEqualTo(1)
        controller.stop()
    }

    @Test
    fun `failed local resume does not overwrite paused state with playing`() = runTest {
        val epub = writeTestEpub(language = "fr-FR")
        val local = FakeLocalTtsEngine()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val controller = TtsController(
            repository = FakeTtsRepository(supported = false),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = local,
            localIoDispatcher = dispatcher,
        )

        controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        runCurrent()
        controller.playPause()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Paused)

        local.resumeResult = false
        controller.playPause()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Paused)
        controller.stop()
    }

    @Test
    fun `skip and speed controls before source resolution keep session healthy and preserve speed`() = runTest {
        val epub = writeTestEpub(language = "fr-FR")
        val local = FakeLocalTtsEngine()
        val settingsStore = InMemoryReaderSettingsStore()
        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val controller = TtsController(
            repository = FakeTtsRepository(supported = false),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = local,
            settingsStore = settingsStore,
            localIoDispatcher = dispatcher,
        )

        controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        controller.nextBlock()
        controller.setSpeed(1.75)
        runCurrent()
        assertThat(controller.state.value?.source).isEqualTo(TtsSource.Local)
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Playing)
        assertThat(controller.state.value?.speed).isEqualTo(1.75)
        assertThat(local.lastSpeed).isEqualTo(1.75)
        assertThat(settingsStore.current.localTtsSpeed).isEqualTo(1.75)
        controller.stop()
    }

    @Test
    fun `preview indicator clears on failed local resume and external pause while paused`() = runTest {
        val epub = writeTestEpub(language = "fr-FR")
        val local = FakeLocalTtsEngine().apply { deferPreviewDone = true }
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val controller = TtsController(
            repository = FakeTtsRepository(supported = false),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = local,
            localIoDispatcher = dispatcher,
        )

        controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        runCurrent()
        controller.playPause()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Paused)

        // Failed local resume clears preview marker while preserving Paused status.
        controller.previewVoice(local.voiceList[1])
        assertThat(controller.state.value?.previewingVoiceId).isEqualTo(local.voiceList[1].id)
        local.resumeResult = false
        controller.playPause()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Paused)
        assertThat(controller.state.value?.previewingVoiceId).isNull()

        // External pause while already paused also clears preview marker.
        controller.previewVoice(local.voiceList[1])
        assertThat(controller.state.value?.previewingVoiceId).isEqualTo(local.voiceList[1].id)
        local.triggerExternalPause()
        assertThat(controller.state.value?.status).isEqualTo(TtsStatus.Paused)
        assertThat(controller.state.value?.previewingVoiceId).isNull()
        controller.stop()
    }

    @Test
    fun `local voice and speed saves remain independent`() = runTest {
        val epub = writeTestEpub(language = "fr-FR")
        val local = FakeLocalTtsEngine()
        val settingsStore = InMemoryReaderSettingsStore()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val testScope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val controller = TtsController(
            repository = FakeTtsRepository(supported = false),
            engine = FakeAudioEngine(),
            serviceHost = FakeServiceHost(),
            scope = testScope,
            stopOtherPlayback = {},
            localEngine = local,
            settingsStore = settingsStore,
            localIoDispatcher = dispatcher,
        )

        controller.start(TtsStartRequest(BookId("1"), FileId("10"), "Secret", null, 0, 0, epubPath = epub))
        runCurrent()

        settingsStore.gate = gate
        controller.selectVoice(local.voiceList[1])
        controller.setSpeed(1.5)
        gate.complete(Unit)
        runCurrent()

        assertThat(settingsStore.current.localTtsVoicesByLanguage["en"]).isEqualTo(local.voiceList[1].id)
        assertThat(settingsStore.current.localTtsSpeed).isEqualTo(1.5)
        controller.stop()
    }
}
