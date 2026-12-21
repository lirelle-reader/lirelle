package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.model.TtsChapterBlock
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Profile-scoped iOS TTS controller backed by Apple's `AVSpeechSynthesizer`, `AVAudioSession`,
 * and `MPNowPlayingInfoCenter`.
 *
 * Drives chapter block loading, real-time word-boundary highlighting, voice selection, rate/pitch
 * adjustments, Lock Screen / Control Center remote commands, and mutual exclusion with the
 * audiobook / read-along player.
 */
@Suppress("TooManyFunctions") // Implements TtsPlaybackControls + pitch, lifecycle, and chapter transitions.
class IosTtsController internal constructor(
    private val repository: TtsRepository,
    private val engine: IosSpeechEngine,
    private val scope: CoroutineScope,
    private val stopOtherPlayback: () -> Unit,
) : TtsPlaybackControls {

    private val mutableState = MutableStateFlow<TtsSessionState?>(null)
    override val state: StateFlow<TtsSessionState?> = mutableState.asStateFlow()

    private val chapterBlocks = mutableMapOf<Int, List<TtsChapterBlock>>()
    private var activeJob: Job? = null
    private var chapterPrefetchJob: Job? = null
    private var playbackGeneration: Long = 0L
    private var utteranceStale: Boolean = false
    private var sessionActivated: Boolean = false
    private var pitch: Float = IosTtsDefaultPitch

    override fun start(request: TtsStartRequest) {
        stopOtherPlayback()
        resetPlayback()
        chapterBlocks.clear()

        val startBlock = request.blockIndex.coerceAtLeast(0)
        val voices = engine.availableVoices()
        val initial = TtsSessionState(
            bookId = request.bookId,
            fileId = request.fileId,
            title = request.title,
            coverUrl = request.coverUrl,
            chapterIndex = request.chapterIndex,
            blockIndex = startBlock,
            blockCount = 0,
            blockText = "",
            status = TtsStatus.Loading,
            voices = voices,
        )
        publish(initial)

        activeJob = scope.launch {
            val resolved = resolveVoiceAndSpeed(request.bookId, voices)
            applyResolvedConfig(resolved)
            ensureSessionActivated()
            playBlock(request.chapterIndex, startBlock)
        }
    }

    override fun playPause() {
        val current = mutableState.value ?: return
        when (current.status) {
            TtsStatus.Playing -> pauseInternal(current)
            TtsStatus.Paused -> resumeInternal(current)
            TtsStatus.Error -> retry()
            TtsStatus.Loading -> Unit
        }
    }

    override fun nextBlock() {
        val current = mutableState.value ?: return
        resetPlayback()
        activeJob = scope.launch {
            val blocks = loadChapterBlocks(current.fileId, current.chapterIndex) ?: run {
                publish(mutableState.value?.copy(status = TtsStatus.Error))
                return@launch
            }
            if (current.blockIndex + 1 < blocks.size) {
                playBlock(current.chapterIndex, current.blockIndex + 1)
            } else {
                advanceToNextChapter(current.fileId, current.chapterIndex + 1)
            }
        }
    }

    override fun previousBlock() {
        val current = mutableState.value ?: return
        resetPlayback()
        activeJob = scope.launch {
            if (current.blockIndex > 0) {
                playBlock(current.chapterIndex, current.blockIndex - 1)
            } else if (current.chapterIndex > 0) {
                val prevBlocks = loadChapterBlocks(current.fileId, current.chapterIndex - 1)
                if (!prevBlocks.isNullOrEmpty()) {
                    playBlock(current.chapterIndex - 1, prevBlocks.lastIndex)
                } else {
                    playBlock(current.chapterIndex, 0)
                }
            } else {
                playBlock(0, 0)
            }
        }
    }

    override fun retry() {
        val current = mutableState.value ?: return
        resetPlayback()
        activeJob = scope.launch {
            if (current.voiceId == null) {
                val voices = current.voices.ifEmpty { engine.availableVoices() }
                val resolved = resolveVoiceAndSpeed(current.bookId, voices)
                applyResolvedConfig(resolved)
            }
            ensureSessionActivated()
            playBlock(current.chapterIndex, current.blockIndex)
        }
    }

    override fun loadVoices() {
        val current = mutableState.value ?: return
        if (current.voices.isNotEmpty()) return
        val voices = engine.availableVoices()
        publish(current.copy(voices = voices, voicesLoading = false, voicesError = false))
    }

    override fun selectVoice(voice: TtsVoice) {
        val current = mutableState.value ?: return
        val updated = current.copy(
            providerId = voice.providerId,
            voiceId = voice.id,
            voiceName = voice.shortName.ifBlank { voice.name },
        )
        publish(updated)
        when (current.status) {
            TtsStatus.Playing, TtsStatus.Loading -> retry()
            TtsStatus.Paused -> utteranceStale = true
            TtsStatus.Error -> Unit
        }
    }

    override fun setSpeed(speed: Double) {
        val current = mutableState.value ?: return
        val clamped = speed.coerceIn(IosTtsMinSpeed, IosTtsMaxSpeed)
        publish(current.copy(speed = clamped))
        when (current.status) {
            TtsStatus.Playing, TtsStatus.Loading -> retry()
            TtsStatus.Paused -> utteranceStale = true
            TtsStatus.Error -> Unit
        }
    }

    /** Adjusts speech pitch multiplier (`0.5..2.0`, default `1.0`). */
    fun setPitch(pitchMultiplier: Float) {
        pitch = pitchMultiplier.coerceIn(IosTtsMinPitch, IosTtsMaxPitch)
        val current = mutableState.value ?: return
        when (current.status) {
            TtsStatus.Playing, TtsStatus.Loading -> retry()
            TtsStatus.Paused -> utteranceStale = true
            TtsStatus.Error -> Unit
        }
    }

    override fun previewVoice(voice: TtsVoice) {
        val current = mutableState.value ?: return
        publish(current.copy(previewingVoiceId = voice.id))
        val sampleText = voice.name.ifBlank { voice.shortName.ifBlank { voice.locale } }
        engine.speakPreview(
            request = IosSpeechRequest(
                text = sampleText,
                voiceId = voice.id,
                rate = mapSpeedToAvRate(current.speed),
                pitch = pitch,
            ),
            onDone = {
                mutableState.update { state ->
                    if (state?.previewingVoiceId == voice.id) state.copy(previewingVoiceId = null) else state
                }
            },
        )
    }

    override fun stop() {
        engine.stopPreview()
        resetPlayback()
        chapterBlocks.clear()
        deactivateSessionIfNeeded()
        publish(null)
    }

    /** Releases native `AVSpeechSynthesizer`, `AVAudioSession`, and `MPNowPlayingInfoCenter` bindings. */
    fun release() {
        stop()
        engine.release()
    }

    private fun pauseInternal(current: TtsSessionState) {
        engine.pause()
        publish(current.copy(status = TtsStatus.Paused))
    }

    private fun resumeInternal(current: TtsSessionState) {
        if (utteranceStale) {
            utteranceStale = false
            retry()
        } else {
            engine.resume()
            publish(current.copy(status = TtsStatus.Playing))
        }
    }

    private fun ensureSessionActivated() {
        if (sessionActivated) return
        sessionActivated = true
        engine.activateSession(
            callbacks = AudioSessionCallbacks(
                onPause = {
                    val current = mutableState.value ?: return@AudioSessionCallbacks
                    if (current.status == TtsStatus.Playing) pauseInternal(current)
                },
                onResume = {
                    val current = mutableState.value ?: return@AudioSessionCallbacks
                    if (current.status == TtsStatus.Paused) resumeInternal(current)
                },
            ),
            remoteHandlers = RemoteCommandHandlers(
                onPlay = {
                    val current = mutableState.value ?: return@RemoteCommandHandlers
                    if (current.status == TtsStatus.Paused) resumeInternal(current)
                },
                onPause = {
                    val current = mutableState.value ?: return@RemoteCommandHandlers
                    if (current.status == TtsStatus.Playing) pauseInternal(current)
                },
                onTogglePlayPause = { playPause() },
                onSkipBackward = { previousBlock() },
                onSkipForward = { nextBlock() },
                onSeekToMs = { },
                onNextChapter = { nextBlock() },
                onPreviousChapter = { previousBlock() },
            ),
        )
    }

    private fun deactivateSessionIfNeeded() {
        if (!sessionActivated) return
        sessionActivated = false
        engine.deactivateSession()
    }

    private suspend fun resolveVoiceAndSpeed(bookId: BookId, voices: List<TtsVoice>): ResolvedConfig {
        val prefs = (repository.bookPreferences(bookId) as? ApiResult.Success)?.value
        val matched = prefs?.voiceId?.let { id -> voices.firstOrNull { it.id == id } }
            ?: pickDefaultVoice(voices)
        val speed = prefs?.speed?.coerceIn(IosTtsMinSpeed, IosTtsMaxSpeed) ?: IosTtsDefaultSpeed
        return ResolvedConfig(voice = matched, speed = speed, voices = voices)
    }

    private fun pickDefaultVoice(voices: List<TtsVoice>): TtsVoice? {
        if (voices.isEmpty()) return null
        val deviceLang = engine.deviceLanguageCode().lowercase()
        return voices.firstOrNull { it.locale.lowercase().startsWith(deviceLang) } ?: voices.first()
    }

    private fun applyResolvedConfig(resolved: ResolvedConfig) {
        val voice = resolved.voice
        publish(
            mutableState.value?.copy(
                providerId = voice?.providerId ?: IosTtsProviderId,
                voiceId = voice?.id,
                voiceName = voice?.shortName?.ifBlank { voice.name },
                speed = resolved.speed,
                voices = resolved.voices,
            ),
        )
    }

    private suspend fun playBlock(chapterIndex: Int, blockIndex: Int) {
        val current = mutableState.value ?: return
        val blocks = loadChapterBlocks(current.fileId, chapterIndex)
        when {
            blocks == null -> publish(current.copy(status = TtsStatus.Error))
            blocks.isEmpty() -> advanceToNextChapter(current.fileId, chapterIndex + 1)
            else -> speakResolvedBlock(current, chapterIndex, blockIndex, blocks)
        }
    }

    private fun speakResolvedBlock(
        current: TtsSessionState,
        chapterIndex: Int,
        blockIndex: Int,
        blocks: List<TtsChapterBlock>,
    ) {
        val clampedIndex = blockIndex.coerceIn(0, blocks.lastIndex)
        val block = blocks[clampedIndex]
        publish(
            current.copy(
                chapterIndex = chapterIndex,
                blockIndex = clampedIndex,
                blockCount = blocks.size,
                blockText = block.text,
                status = TtsStatus.Playing,
                activeWord = null,
            ),
        )

        if (clampedIndex == blocks.lastIndex) {
            chapterPrefetchJob?.cancel()
            chapterPrefetchJob = scope.launch { loadChapterBlocks(current.fileId, chapterIndex + 1) }
        }

        val gen = playbackGeneration
        engine.speak(
            request = IosSpeechRequest(
                text = block.text,
                voiceId = current.voiceId,
                rate = mapSpeedToAvRate(current.speed),
                pitch = pitch,
            ),
            callbacks = IosSpeechCallbacks(
                onWord = { charStart, charLength ->
                    if (gen != playbackGeneration) return@IosSpeechCallbacks
                    val active = buildActiveWord(block.text, charStart, charLength) ?: return@IosSpeechCallbacks
                    mutableState.update { state ->
                        if (state != null && state.activeWord != active) state.copy(activeWord = active) else state
                    }
                },
                onCompleted = {
                    if (gen == playbackGeneration) onBlockCompleted(chapterIndex, clampedIndex, blocks.size)
                },
                onCancelled = {
                    // Intentional stop/skip increments playbackGeneration; ignore stale cancellations.
                },
            ),
        )
    }

    private fun onBlockCompleted(chapterIndex: Int, blockIndex: Int, blockCount: Int) {
        val current = mutableState.value ?: return
        activeJob = scope.launch {
            if (blockIndex + 1 < blockCount) {
                playBlock(chapterIndex, blockIndex + 1)
            } else {
                advanceToNextChapter(current.fileId, chapterIndex + 1)
            }
        }
    }

    private suspend fun advanceToNextChapter(fileId: FileId, nextChapter: Int) {
        val first = loadChapterBlocksResult(fileId, nextChapter)
        if (first is ChapterLoad.Loaded && first.blocks.isNotEmpty()) {
            playBlock(nextChapter, 0)
            return
        }
        if (first !is ChapterLoad.Loaded) {
            handleChapterLoadFailure(first)
            return
        }
        // Skip one empty chapter (e.g. cover/divider page).
        when (val after = loadChapterBlocksResult(fileId, nextChapter + 1)) {
            is ChapterLoad.Loaded -> if (after.blocks.isEmpty()) stop() else playBlock(nextChapter + 1, 0)
            else -> handleChapterLoadFailure(after)
        }
    }

    private fun handleChapterLoadFailure(load: ChapterLoad) {
        when (load) {
            ChapterLoad.NotFound -> stop()
            ChapterLoad.Error -> publish(mutableState.value?.copy(status = TtsStatus.Error))
            is ChapterLoad.Loaded -> Unit
        }
    }

    private suspend fun loadChapterBlocks(fileId: FileId, chapterIndex: Int): List<TtsChapterBlock>? =
        (loadChapterBlocksResult(fileId, chapterIndex) as? ChapterLoad.Loaded)?.blocks

    private suspend fun loadChapterBlocksResult(fileId: FileId, chapterIndex: Int): ChapterLoad {
        chapterBlocks[chapterIndex]?.let { return ChapterLoad.Loaded(it) }
        return when (val res = repository.chapterText(fileId, chapterIndex)) {
            is ApiResult.Success -> ChapterLoad.Loaded(res.value.blocks.also { chapterBlocks[chapterIndex] = it })
            is ApiResult.Failure -> if (res.error is ApiError.NotFound) ChapterLoad.NotFound else ChapterLoad.Error
        }
    }

    private fun resetPlayback() {
        playbackGeneration++
        utteranceStale = false
        activeJob?.cancel()
        activeJob = null
        chapterPrefetchJob?.cancel()
        chapterPrefetchJob = null
        engine.stop()
    }

    private fun publish(next: TtsSessionState?) {
        mutableState.value = next
        if (next != null && sessionActivated) {
            val rate = if (next.status == TtsStatus.Playing) next.speed.toFloat() else 0f
            engine.updateNowPlaying(
                NowPlayingMetadata(
                    title = next.title,
                    artist = next.voiceName,
                    playbackRate = rate,
                ),
            )
        }
    }

    private data class ResolvedConfig(
        val voice: TtsVoice?,
        val speed: Double,
        val voices: List<TtsVoice>,
    )

    private sealed interface ChapterLoad {
        data class Loaded(val blocks: List<TtsChapterBlock>) : ChapterLoad
        data object NotFound : ChapterLoad
        data object Error : ChapterLoad
    }
}

/**
 * Extracts a [TtsActiveWord] from `AVSpeechSynthesizer`'s `willSpeakRangeOfSpeechString` callback
 * for synchronized word-level highlighting in Foliate's `tts.js`.
 */
internal fun buildActiveWord(blockText: String, charStart: Int, charLength: Int): TtsActiveWord? {
    if (charStart < 0 || charLength <= 0 || charStart >= blockText.length) return null
    val end = (charStart + charLength).coerceAtMost(blockText.length)
    val word = blockText.substring(charStart, end).trim()
    if (word.isEmpty()) return null
    var index = 0
    var inToken = false
    for (i in 0 until charStart) {
        val isWordChar = blockText[i].isLetterOrDigit()
        if (isWordChar && !inToken) {
            index++
            inToken = true
        } else if (!isWordChar) {
            inToken = false
        }
    }
    return TtsActiveWord(index = index, word = word, startSec = 0.0, endSec = 0.0)
}
