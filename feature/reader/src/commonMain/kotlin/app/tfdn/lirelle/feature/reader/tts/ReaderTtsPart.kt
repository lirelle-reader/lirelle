package app.tfdn.lirelle.feature.reader.tts

import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.feature.player.tts.TtsPlaybackControls
import app.tfdn.lirelle.feature.player.tts.TtsSessionState
import app.tfdn.lirelle.feature.player.tts.TtsSource
import app.tfdn.lirelle.feature.player.tts.TtsStartRequest
import app.tfdn.lirelle.feature.player.tts.TtsStatus
import app.tfdn.lirelle.feature.reader.ReaderCore
import app.tfdn.lirelle.feature.reader.bridge.HostMessage
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Bridges [TtsPlaybackControls] (background audio + mini-player) with the EPUB reader's WebView. */
@Suppress("TooManyFunctions") // Implements ReaderTtsActions + reader lifecycle hooks.
internal class ReaderTtsPart(
    private val core: ReaderCore,
    private val controller: TtsPlaybackControls?,
    private val repository: TtsRepository,
    private val network: StateFlow<NetworkState>,
    private val clearSelection: () -> Unit,
) : ReaderTtsActions {

    private var nextRequestId = 1
    private var pendingRequestId: Int? = null
    private var lastSentMark: HostMessage.TtsMark? = null
    private var availabilityJob: Job? = null

    fun start() {
        core.scope.launch {
            network.collect {
                refreshAvailability()
            }
        }
        val activeController = controller ?: return
        core.scope.launch {
            activeController.state.collect { session ->
                applySession(session)
            }
        }
    }

    private fun applySession(session: TtsSessionState?, resetMark: Boolean = false) {
        val openedFileId = core.book?.file?.id
        val mine = session?.takeIf {
            it.bookId == core.bookId && (openedFileId == null || it.fileId == openedFileId)
        }
        core.update {
            it.copy(
                tts = it.tts.copy(
                    session = mine,
                    sheetOpen = if (mine == null) false else it.tts.sheetOpen,
                ),
            )
        }
        if (resetMark) lastSentMark = null
        syncWebViewMark(mine, core.current.tts.following)
        if (mine?.status == TtsStatus.Error) {
            refreshAvailability()
        }
    }

    fun onResumed() {
        if (controller == null) return
        refreshAvailability()
    }

    private fun refreshAvailability() {
        availabilityJob?.cancel()
        availabilityJob = core.scope.launch {
            val activeController = controller
            val isEpub = core.book?.epubPath != null
            val serverOk = network.value.online && repository.supportsTts() && network.value.online
            val localOk = activeController?.isLocalAvailable() == true
            val available = activeController != null && isEpub && (localOk || serverOk)
            core.update { it.copy(tts = it.tts.copy(available = available)) }
        }
    }

    fun onOpened() {
        refreshAvailability()
        applySession(controller?.state?.value, resetMark = true)
    }

    fun onUserMove() {
        if (!core.current.tts.active || !core.current.tts.following) return
        core.update { it.copy(tts = it.tts.copy(following = false)) }
        syncWebViewMark(core.current.tts.session, follow = false)
    }

    fun onMessage(message: PageMessage.TtsFound) {
        if (message.requestId != pendingRequestId) return
        pendingRequestId = null
        val fileId = core.fileId ?: return
        val activeController = controller ?: return
        val state = core.current
        lastSentMark = null
        core.update { it.copy(controlsShown = false, tts = it.tts.copy(following = true)) }
        activeController.start(
            TtsStartRequest(
                bookId = core.bookId,
                fileId = fileId,
                title = state.title,
                coverUrl = state.coverUrl,
                chapterIndex = message.sectionIndex,
                blockIndex = message.blockIndex,
                epubPath = core.book?.epubPath,
                cacheKey = core.book?.cacheKey,
            ),
        )
    }

    override fun startTtsHere() {
        if (!core.current.opened || !core.current.tts.available || controller == null) return
        val id = nextRequestId++
        pendingRequestId = id
        core.driver.send(HostMessage.TtsFind(requestId = id, cfi = null))
    }

    override fun startTtsFromSelection() {
        val cfi = core.current.selection?.cfi ?: return
        if (!core.current.opened || !core.current.tts.available || controller == null) return
        clearSelection()
        if (lastSentMark != null) {
            lastSentMark = null
            core.driver.send(HostMessage.TtsClear)
        }
        val id = nextRequestId++
        pendingRequestId = id
        core.driver.send(HostMessage.TtsFind(requestId = id, cfi = cfi))
    }

    override fun ttsPlayPause() {
        controller?.playPause()
    }

    override fun ttsNextBlock() {
        core.update { it.copy(tts = it.tts.copy(following = true)) }
        controller?.nextBlock()
    }

    override fun ttsPreviousBlock() {
        core.update { it.copy(tts = it.tts.copy(following = true)) }
        controller?.previousBlock()
    }

    override fun ttsRetry() {
        controller?.retry()
    }

    override fun ttsStop() {
        pendingRequestId = null
        controller?.stop()
        core.update { it.copy(tts = it.tts.copy(sheetOpen = false, following = true)) }
    }

    override fun ttsBackToSpeech() {
        core.update { it.copy(tts = it.tts.copy(following = true)) }
        lastSentMark = null
        syncWebViewMark(core.current.tts.session, follow = true)
    }

    override fun openTtsSettings() {
        controller?.loadVoices()
        core.update { it.copy(controlsShown = false, tts = it.tts.copy(sheetOpen = true)) }
    }

    override fun closeTtsSettings() {
        core.update { it.copy(tts = it.tts.copy(sheetOpen = false)) }
    }

    override fun selectTtsVoice(voice: TtsVoice) {
        controller?.selectVoice(voice)
    }

    override fun setTtsSpeed(speed: Double) {
        controller?.setSpeed(speed)
    }

    override fun previewTtsVoice(voice: TtsVoice) {
        controller?.previewVoice(voice)
    }

    override fun switchTtsSource(source: TtsSource, persist: Boolean) {
        controller?.switchSource(source, persist)
    }

    fun onBack(): Boolean {
        if (!core.current.tts.sheetOpen) return false
        closeTtsSettings()
        return true
    }

    private fun syncWebViewMark(session: TtsSessionState?, follow: Boolean) {
        if (!core.current.opened) return
        if (session == null) {
            if (lastSentMark != null) {
                lastSentMark = null
                core.driver.send(HostMessage.TtsClear)
            }
            return
        }
        val mark = HostMessage.TtsMark(
            sectionIndex = session.chapterIndex,
            blockIndex = session.blockIndex,
            word = session.activeWord?.word,
            wordIndex = session.activeWord?.index,
            paused = session.status != TtsStatus.Playing,
            follow = follow,
        )
        if (mark != lastSentMark) {
            lastSentMark = mark
            core.driver.send(mark)
        }
    }
}
