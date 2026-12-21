package app.tfdn.lirelle.feature.player.tts

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.platform.defaultLocaleTag
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.model.TtsCaptionedAudio
import app.tfdn.lirelle.core.library.model.TtsChapterBlock
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.library.model.TtsWordTiming
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val WordTickMillis = 50L
private const val MaxCachedClips = 6
private const val DefaultSpeed = 1.0
private const val MinSpeed = 0.5
private const val MaxSpeed = 2.5

/**
 * Profile-scoped orchestrator for BookOrbit server-side captioned TTS read-along.
 * Drives chapter block loading, N+1 synthesis prefetching, word-level timing ticks, background
 * service / Now Playing lifecycle, and mutual exclusion with the audiobook/read-along player.
 */
@Suppress("TooManyFunctions") // Orchestrates playback, prefetching, voices, and speed controls.
class TtsController(
    private val repository: TtsRepository,
    private val engine: TtsAudioEngine,
    private val serviceHost: TtsServiceHost,
    private val scope: CoroutineScope,
    private val stopOtherPlayback: () -> Unit,
) : TtsPlaybackControls {
    private val mutableState = MutableStateFlow<TtsSessionState?>(null)
    override val state: StateFlow<TtsSessionState?> = mutableState.asStateFlow()

    private val chapterBlocks = mutableMapOf<Int, List<TtsChapterBlock>>()
    private val clipCache = LinkedHashMap<ClipCacheKey, TtsCaptionedAudio>()
    private var activeJob: Job? = null
    private var prefetchJob: Deferred<TtsCaptionedAudio?>? = null
    private var prefetchKey: ClipCacheKey? = null
    private var chapterPrefetchJob: Job? = null
    private var previewJob: Job? = null
    private var voicesJob: Job? = null
    private var savePrefsJob: Job? = null
    private var wordTickerJob: Job? = null
    private var currentWords: List<TtsWordTiming> = emptyList()
    private var playbackGeneration: Long = 0L
    private var clipStale: Boolean = false

    init {
        engine.setOnExternalPause {
            val current = mutableState.value ?: return@setOnExternalPause
            if (current.status == TtsStatus.Playing) {
                wordTickerJob?.cancel()
                publish(current.copy(status = TtsStatus.Paused))
            }
        }
    }

    /** Starts TTS playback for [request]. */
    override fun start(request: TtsStartRequest) {
        stopOtherPlayback()
        voicesJob?.cancel()
        voicesJob = null
        previewJob?.cancel()
        previewJob = null
        engine.stopPreview()
        resetPlayback()
        chapterBlocks.clear()
        clipCache.clear()

        val startBlock = request.blockIndex.coerceAtLeast(0)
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
        )
        publish(initial)

        activeJob = scope.launch {
            val resolved = resolveVoiceAndSpeed(request.bookId)
            if (resolved == null) {
                publish(mutableState.value?.copy(status = TtsStatus.Error))
                return@launch
            }
            applyResolvedConfig(resolved)
            playBlock(request.chapterIndex, startBlock)
        }
    }

    override fun playPause() {
        val current = mutableState.value ?: return
        when (current.status) {
            TtsStatus.Playing -> {
                engine.pause()
                wordTickerJob?.cancel()
                publish(current.copy(status = TtsStatus.Paused))
            }
            TtsStatus.Paused -> {
                if (clipStale) {
                    clipStale = false
                    retry()
                } else {
                    previewJob?.cancel()
                    previewJob = null
                    engine.resume()
                    publish(current.copy(status = TtsStatus.Playing, previewingVoiceId = null))
                    startWordTicker()
                }
            }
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
        previewJob?.cancel()
        previewJob = null
        engine.stopPreview()
        if (current.previewingVoiceId != null) {
            publish(current.copy(previewingVoiceId = null))
        }
        resetPlayback()
        activeJob = scope.launch {
            if (current.providerId == null || current.voiceId == null) {
                val resolved = resolveVoiceAndSpeed(current.bookId)
                if (resolved == null) {
                    publish(mutableState.value?.copy(status = TtsStatus.Error))
                    return@launch
                }
                applyResolvedConfig(resolved)
            }
            playBlock(current.chapterIndex, current.blockIndex)
        }
    }

    override fun loadVoices() {
        val current = mutableState.value ?: return
        if (current.voices.isNotEmpty() || current.voicesLoading) return
        publish(current.copy(voicesLoading = true, voicesError = false))
        voicesJob?.cancel()
        voicesJob = scope.launch {
            when (val res = repository.voices()) {
                is ApiResult.Success -> publish(
                    mutableState.value?.copy(voices = res.value, voicesLoading = false, voicesError = false),
                )
                is ApiResult.Failure -> publish(
                    mutableState.value?.copy(voicesLoading = false, voicesError = true),
                )
            }
        }
    }

    override fun selectVoice(voice: TtsVoice) {
        val current = mutableState.value ?: return
        clipCache.clear()
        val updated = current.copy(
            providerId = voice.providerId,
            voiceId = voice.id,
            voiceName = voice.shortName.ifBlank { voice.name },
        )
        publish(updated)
        savePrefsJob?.cancel()
        savePrefsJob = scope.launch {
            repository.saveBookPreferences(current.bookId, voice.providerId, voice.id, current.speed)
        }
        when (current.status) {
            TtsStatus.Playing, TtsStatus.Loading -> retry()
            TtsStatus.Paused -> clipStale = true
            TtsStatus.Error -> Unit
        }
    }

    override fun setSpeed(speed: Double) {
        val current = mutableState.value ?: return
        val clamped = speed.coerceIn(MinSpeed, MaxSpeed)
        clipCache.clear()
        publish(current.copy(speed = clamped))
        val providerId = current.providerId
        val voiceId = current.voiceId
        if (providerId != null && voiceId != null) {
            savePrefsJob?.cancel()
            savePrefsJob = scope.launch {
                repository.saveBookPreferences(current.bookId, providerId, voiceId, clamped)
            }
        }
        when (current.status) {
            TtsStatus.Playing, TtsStatus.Loading -> retry()
            TtsStatus.Paused -> clipStale = true
            TtsStatus.Error -> Unit
        }
    }

    override fun previewVoice(voice: TtsVoice) {
        val current = mutableState.value ?: return
        previewJob?.cancel()
        publish(current.copy(previewingVoiceId = voice.id))
        previewJob = scope.launch {
            when (val res = repository.previewVoice(voice.providerId, voice.id)) {
                is ApiResult.Success -> engine.playPreview(res.value) {
                    publish(mutableState.value?.copy(previewingVoiceId = null))
                }
                is ApiResult.Failure -> publish(mutableState.value?.copy(previewingVoiceId = null))
            }
        }
    }

    override fun stop() {
        voicesJob?.cancel()
        voicesJob = null
        previewJob?.cancel()
        previewJob = null
        engine.stopPreview()
        resetPlayback()
        chapterBlocks.clear()
        clipCache.clear()
        currentWords = emptyList()
        publish(null)
    }

    /** Stops any active session and releases the underlying audio engine resources. */
    fun release() {
        stop()
        engine.release()
    }

    private fun applyResolvedConfig(resolved: ResolvedTtsConfig) {
        publish(
            mutableState.value?.copy(
                providerId = resolved.providerId,
                voiceId = resolved.voice.id,
                voiceName = resolved.voice.shortName.ifBlank { resolved.voice.name },
                speed = resolved.speed,
                voices = resolved.voices,
            ),
        )
    }

    private suspend fun playBlock(chapterIndex: Int, blockIndex: Int) {
        val current = mutableState.value ?: return
        val providerId = current.providerId ?: return
        val voiceId = current.voiceId ?: return
        val blocks = loadChapterBlocks(current.fileId, chapterIndex)
        when {
            blocks == null -> publish(current.copy(status = TtsStatus.Error))
            blocks.isEmpty() -> advanceToNextChapter(current.fileId, chapterIndex + 1)
            else -> playResolvedBlock(current, chapterIndex, blockIndex, blocks, providerId, voiceId)
        }
    }

    @Suppress("LongParameterList")
    private suspend fun playResolvedBlock(
        current: TtsSessionState,
        chapterIndex: Int,
        blockIndex: Int,
        blocks: List<TtsChapterBlock>,
        providerId: String,
        voiceId: String,
    ) {
        val clampedIndex = blockIndex.coerceIn(0, blocks.lastIndex)
        val block = blocks[clampedIndex]
        publish(
            current.copy(
                chapterIndex = chapterIndex,
                blockIndex = clampedIndex,
                blockCount = blocks.size,
                blockText = block.text,
                status = TtsStatus.Loading,
                activeWord = null,
                previewingVoiceId = null,
            ),
        )

        val clip = synthesizeOrCached(block.text, providerId, voiceId, current.speed)
        if (clip == null) {
            publish(mutableState.value?.copy(status = TtsStatus.Error))
            return
        }
        currentWords = clip.words
        publish(mutableState.value?.copy(status = TtsStatus.Playing, activeWord = null))

        schedulePrefetch(current.fileId, chapterIndex, clampedIndex + 1, blocks, providerId, voiceId, current.speed)

        val gen = playbackGeneration
        engine.play(
            audioBytes = clip.audioBytes,
            format = clip.format,
            onCompleted = {
                if (gen == playbackGeneration) onBlockCompleted(chapterIndex, clampedIndex, blocks.size)
            },
            onError = {
                if (gen == playbackGeneration) {
                    wordTickerJob?.cancel()
                    publish(mutableState.value?.copy(status = TtsStatus.Error))
                }
            },
        )
        startWordTicker()
    }

    private fun onBlockCompleted(chapterIndex: Int, blockIndex: Int, blockCount: Int) {
        wordTickerJob?.cancel()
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

    private suspend fun synthesizeOrCached(
        text: String,
        providerId: String,
        voiceId: String,
        speed: Double,
    ): TtsCaptionedAudio? {
        val key = cacheKey(text, providerId, voiceId, speed)
        clipCache.remove(key)?.let { cached ->
            clipCache[key] = cached
            return cached
        }
        if (prefetchKey == key) {
            prefetchJob?.await()?.let { return it }
        }
        return when (val res = repository.synthesizeCaptioned(text, providerId, voiceId, speed)) {
            is ApiResult.Success -> res.value.also { putCache(key, it) }
            is ApiResult.Failure -> null
        }
    }

    @Suppress("LongParameterList")
    private fun schedulePrefetch(
        fileId: FileId,
        chapterIndex: Int,
        nextBlockIndex: Int,
        blocks: List<TtsChapterBlock>,
        providerId: String,
        voiceId: String,
        speed: Double,
    ) {
        prefetchJob?.cancel()
        prefetchKey = null
        val nextText = blocks.getOrNull(nextBlockIndex)?.text
        if (nextText != null) {
            val key = cacheKey(nextText, providerId, voiceId, speed)
            if (clipCache.containsKey(key)) return
            prefetchKey = key
            prefetchJob = scope.async {
                when (val res = repository.synthesizeCaptioned(nextText, providerId, voiceId, speed)) {
                    is ApiResult.Success -> res.value.also { putCache(key, it) }
                    is ApiResult.Failure -> null
                }
            }
        } else {
            // Prefetch next chapter text list while last block plays.
            chapterPrefetchJob?.cancel()
            chapterPrefetchJob = scope.launch { loadChapterBlocks(fileId, chapterIndex + 1) }
        }
    }

    private fun startWordTicker() {
        wordTickerJob?.cancel()
        val words = currentWords
        if (words.isEmpty()) return
        wordTickerJob = scope.launch {
            while (isActive) {
                val pos = engine.currentPositionSec()
                val found = findActiveWord(words, pos)
                val current = mutableState.value
                if (current != null && current.activeWord != found) {
                    mutableState.update { it?.copy(activeWord = found) }
                }
                delay(WordTickMillis)
            }
        }
    }

    private suspend fun resolveVoiceAndSpeed(bookId: BookId): ResolvedTtsConfig? {
        val voicesRes = repository.voices()
        val voices = (voicesRes as? ApiResult.Success)?.value.orEmpty()
        if (voices.isEmpty()) return null
        val prefs = (repository.bookPreferences(bookId) as? ApiResult.Success)?.value
        val matched = prefs?.voiceId?.let { id -> voices.firstOrNull { it.id == id } }
            ?: pickDefaultVoice(voices)
        val providerId = prefs?.providerId?.takeIf { matched.providerId == it } ?: matched.providerId
        val speed = prefs?.speed?.coerceIn(MinSpeed, MaxSpeed) ?: DefaultSpeed
        return ResolvedTtsConfig(providerId, matched, speed, voices)
    }

    private fun pickDefaultVoice(voices: List<TtsVoice>): TtsVoice {
        val deviceLang = defaultLocaleTag().substringBefore('-').substringBefore('_').lowercase()
        return voices.firstOrNull { it.locale.lowercase().startsWith(deviceLang) }
            ?: voices.first()
    }

    private fun putCache(key: ClipCacheKey, audio: TtsCaptionedAudio) {
        clipCache.remove(key)
        clipCache[key] = audio
        while (clipCache.size > MaxCachedClips) {
            val eldest = clipCache.keys.firstOrNull() ?: break
            clipCache.remove(eldest)
        }
    }

    private fun resetPlayback() {
        playbackGeneration++
        clipStale = false
        cancelJobs()
        engine.stop()
    }

    private fun cancelJobs() {
        activeJob?.cancel()
        activeJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchKey = null
        chapterPrefetchJob?.cancel()
        chapterPrefetchJob = null
        wordTickerJob?.cancel()
        wordTickerJob = null
    }

    private fun publish(next: TtsSessionState?) {
        mutableState.value = next
        serviceHost.update(next)
    }

    private data class ResolvedTtsConfig(
        val providerId: String,
        val voice: TtsVoice,
        val speed: Double,
        val voices: List<TtsVoice>,
    )

    private sealed interface ChapterLoad {
        data class Loaded(val blocks: List<TtsChapterBlock>) : ChapterLoad
        data object NotFound : ChapterLoad
        data object Error : ChapterLoad
    }
}

private data class ClipCacheKey(
    val providerId: String,
    val voiceId: String,
    val speed: Double,
    val text: String,
)

private fun cacheKey(text: String, providerId: String, voiceId: String, speed: Double): ClipCacheKey =
    ClipCacheKey(providerId = providerId, voiceId = voiceId, speed = speed, text = text)

/**
 * Binary-searches [words] for the spoken token at [positionSec].
 * Keeps the last started word active across tiny inter-word silences so the highlight never blinks off.
 */
internal fun findActiveWord(words: List<TtsWordTiming>, positionSec: Double): TtsActiveWord? {
    if (words.isEmpty() || positionSec < words.first().startTimeSec) return null
    var low = 0
    var high = words.lastIndex
    while (low <= high) {
        val mid = (low + high) ushr 1
        val item = words[mid]
        when {
            positionSec < item.startTimeSec -> high = mid - 1
            positionSec > item.endTimeSec -> low = mid + 1
            else -> return TtsActiveWord(mid, item.word, item.startTimeSec, item.endTimeSec)
        }
    }
    val holdIndex = high.coerceIn(0, words.lastIndex)
    val held = words[holdIndex]
    return TtsActiveWord(holdIndex, held.word, held.startTimeSec, held.endTimeSec)
}
