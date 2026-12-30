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
import app.tfdn.lirelle.core.reader.cache.CachedBookKey
import app.tfdn.lirelle.core.reader.cache.ReaderCache
import app.tfdn.lirelle.core.reader.settings.DefaultLocalTtsSpeed
import app.tfdn.lirelle.core.reader.settings.LocalTtsSpeedRange
import app.tfdn.lirelle.core.reader.settings.ReaderSettings
import app.tfdn.lirelle.core.reader.settings.ReaderSettingsStore
import app.tfdn.lirelle.core.reader.settings.normalizeLanguageTag
import app.tfdn.lirelle.core.reader.tts.LocalEpubChapterSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val WordTickMillis = 50L
private const val SeekToleranceSec = 0.05
private const val MaxCachedClips = 6
private const val DefaultSpeed = 1.0
private const val MinSpeed = 0.5
private const val MaxSpeed = 2.5
private const val MaxEmptyChaptersToSkip = 5

/**
 * Profile-scoped orchestrator for both server-side captioned TTS (BookOrbit/Kokoro) and on-device
 * local TTS (`TextToSpeech` / `AVSpeechSynthesizer`). Handles block loading, N+1 prefetching,
 * word-level highlighting, background cache holding, live source switching, and mutual exclusion.
 */
@Suppress("TooManyFunctions", "LongParameterList", "LargeClass") // Dual-engine TTS orchestrator.
class TtsController(
    private val repository: TtsRepository,
    private val engine: TtsAudioEngine,
    private val serviceHost: TtsServiceHost,
    private val scope: CoroutineScope,
    private val stopOtherPlayback: () -> Unit,
    private val localEngine: LocalTtsEngine = NoOpLocalTtsEngine,
    private val settingsStore: ReaderSettingsStore? = null,
    private val readerCache: ReaderCache? = null,
    private val isOnline: () -> Boolean = { true },
    private val localIoDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : TtsPlaybackControls {
    private val mutableState = MutableStateFlow<TtsSessionState?>(null)
    override val state: StateFlow<TtsSessionState?> = mutableState.asStateFlow()

    private val chapterBlocks = mutableMapOf<Int, List<TtsChapterBlock>>()
    private val clipCache = LinkedHashMap<ClipCacheKey, TtsCaptionedAudio>()
    private var localChapterSource: LocalEpubChapterSource? = null
    private var heldCacheKey: CachedBookKey? = null
    private var activeJob: Job? = null
    private var prefetchJob: Deferred<TtsCaptionedAudio?>? = null
    private var prefetchKey: ClipCacheKey? = null
    private var chapterPrefetchJob: Job? = null
    private var previewJob: Job? = null
    private var voicesJob: Job? = null
    private var saveVoiceJob: Job? = null
    private var saveSpeedJob: Job? = null
    private var wordTickerJob: Job? = null
    private var currentWords: List<TtsWordTiming> = emptyList()
    private var playbackGeneration: Long = 0L
    private var clipStale: Boolean = false
    private var sourceResolved: Boolean = false
    private var pendingSpeedOverride: Double? = null
    private var resumeLocalCharOffset: Int = 0
    private var resumeWordIndex: Int? = null

    init {
        val externalPause: () -> Unit = {
            val current = mutableState.value
            if (current != null) {
                when {
                    current.status == TtsStatus.Playing -> {
                        wordTickerJob?.cancel()
                        publish(current.copy(status = TtsStatus.Paused, previewingVoiceId = null))
                    }
                    current.previewingVoiceId != null -> {
                        publish(current.copy(previewingVoiceId = null))
                    }
                }
            }
        }
        engine.setOnExternalPause(externalPause)
        localEngine.setOnExternalPause(externalPause)
    }

    override suspend fun isLocalAvailable(): Boolean = localEngine.isAvailable()

    /** Starts TTS playback for [request], automatically selecting Server or Local engine. */
    override fun start(request: TtsStartRequest) {
        stopOtherPlayback()
        cancelAuxJobs()
        resetPlayback()
        clearResumePosition()
        sourceResolved = false
        pendingSpeedOverride = null
        chapterBlocks.clear()
        clipCache.clear()
        acquireLocalEpub(request)

        val startBlock = request.blockIndex.coerceAtLeast(0)
        publish(
            TtsSessionState(
                bookId = request.bookId,
                fileId = request.fileId,
                title = request.title,
                coverUrl = request.coverUrl,
                chapterIndex = request.chapterIndex,
                blockIndex = startBlock,
                blockCount = 0,
                blockText = "",
                status = TtsStatus.Loading,
            ),
        )

        activeJob = scope.launch {
            selectInitialSourceAndPlay(request.bookId, request.chapterIndex, startBlock)
        }
    }

    private suspend fun selectInitialSourceAndPlay(bookId: BookId, chapterIndex: Int, blockIndex: Int) {
        val serverAvail = isOnline() && repository.supportsTts()
        val localAvail = localEngine.isAvailable() && localChapterSource != null
        val settings = settingsStore?.settings?.first()
        val source = chooseInitialSource(serverAvail, localAvail, settings?.ttsPreferLocal == true)
        val bookLang = localChapterSource?.language()
        sourceResolved = true
        publish(
            mutableState.value?.copy(
                source = source,
                serverAvailable = serverAvail,
                localAvailable = localAvail,
                bookLanguage = bookLang,
            ),
        )
        resolveAndPlay(bookId, source, chapterIndex, blockIndex, settings)
    }

    override fun switchSource(source: TtsSource, persist: Boolean) {
        val current = mutableState.value ?: return
        if (persist && settingsStore != null) {
            scope.launch { settingsStore.update { it.copy(ttsPreferLocal = source == TtsSource.Local) } }
        }
        if (current.source == source && current.status != TtsStatus.Error) return

        cancelAuxJobs()
        resetPlayback()
        sourceResolved = false
        chapterBlocks.clear()
        clipCache.clear()
        publish(
            current.copy(
                source = source,
                status = TtsStatus.Loading,
                providerId = null,
                voiceId = null,
                voiceName = null,
                voices = emptyList(),
                voicesLoading = false,
                voicesError = false,
                previewingVoiceId = null,
                activeWord = null,
            ),
        )
        activeJob = scope.launch {
            val serverAvail = isOnline() && repository.supportsTts()
            val localAvail = localEngine.isAvailable() && localChapterSource != null
            sourceResolved = true
            publish(mutableState.value?.copy(serverAvailable = serverAvail, localAvailable = localAvail))
            resolveAndPlay(
                current.bookId,
                source,
                current.chapterIndex,
                current.blockIndex,
                settingsStore?.settings?.first(),
            )
        }
    }

    override fun playPause() {
        val current = mutableState.value ?: return
        when (current.status) {
            TtsStatus.Playing -> {
                if (current.source == TtsSource.Local) localEngine.pause() else engine.pause()
                wordTickerJob?.cancel()
                publish(current.copy(status = TtsStatus.Paused))
            }
            TtsStatus.Paused -> resumeCurrent(current)
            TtsStatus.Error -> retry()
            TtsStatus.Loading -> Unit
        }
    }

    private fun resumeCurrent(current: TtsSessionState) {
        if (clipStale) {
            clipStale = false
            retry()
            return
        }
        stopPreviews()
        if (current.source == TtsSource.Local) {
            if (localEngine.resume()) {
                publish(current.copy(status = TtsStatus.Playing, previewingVoiceId = null))
            } else if (current.previewingVoiceId != null) {
                publish(current.copy(previewingVoiceId = null))
            }
        } else {
            engine.resume()
            publish(current.copy(status = TtsStatus.Playing, previewingVoiceId = null))
            startWordTicker()
        }
    }

    override fun nextBlock() {
        val current = mutableState.value ?: return
        if (!sourceResolved || current.providerId == null || current.voiceId == null) return
        resetPlayback()
        clearResumePosition()
        activeJob = scope.launch {
            val blocks = loadChapterBlocks(current.fileId, current.chapterIndex, current.source) ?: run {
                publish(mutableState.value?.copy(status = TtsStatus.Error))
                return@launch
            }
            if (current.blockIndex + 1 < blocks.size) {
                playBlock(current.chapterIndex, current.blockIndex + 1)
            } else {
                advanceToNextChapter(current.fileId, current.chapterIndex + 1, current.source)
            }
        }
    }

    override fun previousBlock() {
        val current = mutableState.value ?: return
        if (!sourceResolved || current.providerId == null || current.voiceId == null) return
        resetPlayback()
        clearResumePosition()
        activeJob = scope.launch {
            if (current.blockIndex > 0) {
                playBlock(current.chapterIndex, current.blockIndex - 1)
            } else if (current.chapterIndex > 0) {
                jumpToPreviousChapterEnd(
                    current.fileId,
                    current.chapterIndex - 1,
                    current.chapterIndex,
                    current.source,
                )
            } else {
                playBlock(0, 0)
            }
        }
    }

    private suspend fun jumpToPreviousChapterEnd(
        fileId: FileId,
        startChapter: Int,
        currentChapter: Int,
        source: TtsSource,
    ) {
        var chapter = startChapter
        var skipped = 0
        while (chapter >= 0 && skipped < MaxEmptyChaptersToSkip) {
            when (val load = loadChapterBlocksResult(fileId, chapter, source)) {
                is ChapterLoad.Loaded -> {
                    if (load.blocks.isNotEmpty()) {
                        playBlock(chapter, load.blocks.lastIndex)
                        return
                    }
                    chapter--
                    skipped++
                }
                ChapterLoad.Error, ChapterLoad.NotFound -> {
                    publish(mutableState.value?.copy(status = TtsStatus.Error))
                    return
                }
            }
        }
        if (chapter < 0) {
            playBlock(0, 0)
        } else {
            playBlock(currentChapter, 0)
        }
    }

    override fun retry() {
        val current = mutableState.value ?: return
        stopPreviews()
        if (current.previewingVoiceId != null) {
            publish(current.copy(previewingVoiceId = null))
        }
        resetPlayback()
        activeJob = scope.launch {
            when {
                !sourceResolved -> selectInitialSourceAndPlay(
                    current.bookId,
                    current.chapterIndex,
                    current.blockIndex,
                )
                current.providerId == null || current.voiceId == null -> resolveAndPlay(
                    current.bookId,
                    current.source,
                    current.chapterIndex,
                    current.blockIndex,
                    settingsStore?.settings?.first(),
                )
                else -> playBlock(current.chapterIndex, current.blockIndex)
            }
        }
    }

    override fun loadVoices() {
        val current = mutableState.value ?: return
        if (current.voices.isNotEmpty() || current.voicesLoading) return
        publish(current.copy(voicesLoading = true, voicesError = false))
        voicesJob?.cancel()
        voicesJob = scope.launch {
            if (current.source == TtsSource.Local) {
                val list = localEngine.voices(online = isOnline())
                publish(
                    mutableState.value?.copy(
                        voices = list,
                        voicesLoading = false,
                        voicesError = list.isEmpty(),
                    ),
                )
            } else {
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
    }

    override fun selectVoice(voice: TtsVoice) {
        val current = mutableState.value ?: return
        clipCache.clear()
        publish(
            current.copy(
                providerId = voice.providerId,
                voiceId = voice.id,
                voiceName = voice.shortName.ifBlank { voice.name },
            ),
        )
        saveVoiceJob?.cancel()
        saveVoiceJob = scope.launch {
            if (current.source == TtsSource.Local) {
                val lang = normalizeLanguageTag(voice.locale)
                    ?: normalizeLanguageTag(current.bookLanguage)
                    ?: normalizeLanguageTag(defaultLocaleTag())
                if (lang != null) {
                    settingsStore?.update {
                        it.copy(localTtsVoicesByLanguage = it.localTtsVoicesByLanguage + (lang to voice.id))
                    }
                }
            } else {
                repository.saveBookPreferences(current.bookId, voice.providerId, voice.id, current.speed)
            }
        }
        restartIfActive(current.status)
    }

    override fun setSpeed(speed: Double) {
        val current = mutableState.value ?: return
        val clamped = speed.coerceIn(MinSpeed, MaxSpeed)
        clipCache.clear()
        publish(current.copy(speed = clamped))
        if (!sourceResolved) {
            pendingSpeedOverride = clamped
            return
        }
        persistSpeed(current.source, current.bookId, current.providerId, current.voiceId, clamped)
        restartIfActive(current.status)
    }

    private fun persistSpeed(
        source: TtsSource,
        bookId: BookId,
        providerId: String?,
        voiceId: String?,
        speed: Double,
    ) {
        saveSpeedJob?.cancel()
        saveSpeedJob = scope.launch {
            if (source == TtsSource.Local) {
                settingsStore?.update { it.copy(localTtsSpeed = speed.coerceIn(LocalTtsSpeedRange)) }
            } else if (providerId != null && voiceId != null) {
                repository.saveBookPreferences(bookId, providerId, voiceId, speed)
            }
        }
    }

    override fun previewVoice(voice: TtsVoice) {
        val current = mutableState.value ?: return
        previewJob?.cancel()
        publish(current.copy(previewingVoiceId = voice.id))
        if (current.source == TtsSource.Local) {
            localEngine.preview(voice, localizedPreviewSample(voice.locale), current.speed) {
                publish(mutableState.value?.copy(previewingVoiceId = null))
            }
        } else {
            previewJob = scope.launch {
                when (val res = repository.previewVoice(voice.providerId, voice.id)) {
                    is ApiResult.Success -> engine.playPreview(res.value) {
                        publish(mutableState.value?.copy(previewingVoiceId = null))
                    }
                    is ApiResult.Failure -> publish(mutableState.value?.copy(previewingVoiceId = null))
                }
            }
        }
    }

    override fun stop() {
        cancelAuxJobs()
        resetPlayback()
        clearResumePosition()
        sourceResolved = false
        pendingSpeedOverride = null
        chapterBlocks.clear()
        clipCache.clear()
        currentWords = emptyList()
        releaseLocalEpub()
        publish(null)
    }

    /** Stops any active session and releases both audio engines and any held EPUB archive. */
    fun release() {
        stop()
        engine.release()
        localEngine.release()
    }

    private suspend fun resolveAndPlay(
        bookId: BookId,
        source: TtsSource,
        chapterIndex: Int,
        blockIndex: Int,
        settings: ReaderSettings?,
    ) {
        val resolved = if (source == TtsSource.Local) {
            resolveLocalConfig(settings)
        } else {
            resolveServerConfig(bookId)
        }
        if (resolved == null) {
            publish(mutableState.value?.copy(status = TtsStatus.Error))
            return
        }
        val deferredSpeed = pendingSpeedOverride
        val effectiveSpeed = deferredSpeed ?: resolved.speed
        pendingSpeedOverride = null
        if (deferredSpeed != null) {
            persistSpeed(source, bookId, resolved.providerId, resolved.voice.id, deferredSpeed)
        }
        publish(
            mutableState.value?.copy(
                providerId = resolved.providerId,
                voiceId = resolved.voice.id,
                voiceName = resolved.voice.shortName.ifBlank { resolved.voice.name },
                speed = effectiveSpeed,
                voices = resolved.voices,
            ),
        )
        playBlock(chapterIndex, blockIndex)
    }

    private suspend fun playBlock(chapterIndex: Int, blockIndex: Int) {
        val current = mutableState.value ?: return
        val providerId = current.providerId ?: return
        val voiceId = current.voiceId ?: return
        val blocks = loadChapterBlocks(current.fileId, chapterIndex, current.source)
        when {
            blocks == null -> publish(current.copy(status = TtsStatus.Error))
            blocks.isEmpty() -> advanceToNextChapter(current.fileId, chapterIndex + 1, current.source)
            current.source == TtsSource.Local -> playLocalBlock(current, chapterIndex, blockIndex, blocks, voiceId)
            else -> playServerBlock(current, chapterIndex, blockIndex, blocks, providerId, voiceId)
        }
    }

    private fun playLocalBlock(
        current: TtsSessionState,
        chapterIndex: Int,
        blockIndex: Int,
        blocks: List<TtsChapterBlock>,
        voiceId: String,
    ) {
        val clampedIndex = blockIndex.coerceIn(0, blocks.lastIndex)
        val block = blocks[clampedIndex]
        val wordSpans = tokenizeBlockWords(block.text)
        val startOffset = when {
            resumeLocalCharOffset in 1 until block.text.length -> resumeLocalCharOffset
            else -> resumeWordIndex?.let { wordSpans.getOrNull(it)?.start } ?: 0
        }
        val initialActive = if (startOffset > 0) wordAtCharOffset(wordSpans, startOffset, startOffset + 1) else null
        publish(
            current.copy(
                chapterIndex = chapterIndex,
                blockIndex = clampedIndex,
                blockCount = blocks.size,
                blockText = block.text,
                status = TtsStatus.Playing,
                activeWord = initialActive,
                previewingVoiceId = null,
            ),
        )
        val gen = playbackGeneration
        localEngine.speak(
            text = block.text,
            voiceId = voiceId,
            speed = current.speed,
            startOffset = startOffset,
            onWord = { charStart, charEnd ->
                if (gen == playbackGeneration) {
                    resumeLocalCharOffset = charStart
                    val active = wordAtCharOffset(wordSpans, charStart, charEnd)
                    if (active != null) {
                        resumeWordIndex = active.index
                        if (mutableState.value?.activeWord != active) {
                            mutableState.update { it?.copy(activeWord = active) }
                        }
                    }
                }
            },
            onCompleted = {
                if (gen == playbackGeneration) onBlockCompleted(chapterIndex, clampedIndex, blocks.size)
            },
            onError = {
                if (gen == playbackGeneration) publish(mutableState.value?.copy(status = TtsStatus.Error))
            },
        )
    }

    private suspend fun playServerBlock(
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
        resumeLocalCharOffset = 0
        currentWords = clip.words
        val startPositionSec = resumeWordIndex
            ?.let { idx -> clip.words.getOrNull(idx)?.startTimeSec }
            ?.takeIf { it > 0.0 }
            ?: 0.0
        val initialActive = if (startPositionSec > 0.0) {
            findActiveWord(clip.words, startPositionSec)
        } else {
            null
        }
        publish(mutableState.value?.copy(status = TtsStatus.Playing, activeWord = initialActive))

        schedulePrefetch(current.fileId, chapterIndex, clampedIndex + 1, blocks, providerId, voiceId, current.speed)

        val gen = playbackGeneration
        engine.play(
            audioBytes = clip.audioBytes,
            format = clip.format,
            startPositionSec = startPositionSec,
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
        startWordTicker(minPositionSec = startPositionSec)
    }

    private fun onBlockCompleted(chapterIndex: Int, blockIndex: Int, blockCount: Int) {
        wordTickerJob?.cancel()
        clearResumePosition()
        val current = mutableState.value ?: return
        activeJob = scope.launch {
            if (blockIndex + 1 < blockCount) {
                playBlock(chapterIndex, blockIndex + 1)
            } else {
                advanceToNextChapter(current.fileId, chapterIndex + 1, current.source)
            }
        }
    }

    private suspend fun advanceToNextChapter(fileId: FileId, startChapter: Int, source: TtsSource) {
        var chapter = startChapter
        var skipped = 0
        while (skipped <= MaxEmptyChaptersToSkip) {
            when (val load = loadChapterBlocksResult(fileId, chapter, source)) {
                is ChapterLoad.Loaded -> {
                    if (load.blocks.isNotEmpty()) {
                        playBlock(chapter, 0)
                        return
                    }
                    chapter++
                    skipped++
                }
                ChapterLoad.NotFound -> {
                    stop()
                    return
                }
                ChapterLoad.Error -> {
                    publish(mutableState.value?.copy(status = TtsStatus.Error))
                    return
                }
            }
        }
        stop()
    }

    private suspend fun loadChapterBlocks(
        fileId: FileId,
        chapterIndex: Int,
        source: TtsSource,
    ): List<TtsChapterBlock>? =
        (loadChapterBlocksResult(fileId, chapterIndex, source) as? ChapterLoad.Loaded)?.blocks

    private suspend fun loadChapterBlocksResult(fileId: FileId, chapterIndex: Int, source: TtsSource): ChapterLoad {
        chapterBlocks[chapterIndex]?.let { return ChapterLoad.Loaded(it) }
        return if (source == TtsSource.Local) {
            val localSource = localChapterSource ?: return ChapterLoad.Error
            val result = localSource.chapterText(chapterIndex)
            if (result == null) {
                ChapterLoad.NotFound
            } else {
                ChapterLoad.Loaded(result.blocks.also { chapterBlocks[chapterIndex] = it })
            }
        } else {
            when (val res = repository.chapterText(fileId, chapterIndex)) {
                is ApiResult.Success -> ChapterLoad.Loaded(res.value.blocks.also { chapterBlocks[chapterIndex] = it })
                is ApiResult.Failure -> if (res.error is ApiError.NotFound) ChapterLoad.NotFound else ChapterLoad.Error
            }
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
            chapterPrefetchJob?.cancel()
            chapterPrefetchJob = scope.launch { loadChapterBlocks(fileId, chapterIndex + 1, TtsSource.Server) }
        }
    }

    private fun startWordTicker(minPositionSec: Double = 0.0) {
        wordTickerJob?.cancel()
        val words = currentWords
        if (words.isEmpty()) return
        wordTickerJob = scope.launch {
            while (isActive) {
                val pos = engine.currentPositionSec()
                if (pos + SeekToleranceSec >= minPositionSec) {
                    val found = findActiveWord(words, pos)
                    if (found != null) {
                        resumeWordIndex = found.index
                    }
                    val current = mutableState.value
                    if (current != null && current.activeWord != found) {
                        mutableState.update { it?.copy(activeWord = found) }
                    }
                }
                delay(WordTickMillis)
            }
        }
    }

    private suspend fun resolveLocalConfig(settings: ReaderSettings?): ResolvedTtsConfig? {
        val voices = localEngine.voices(online = isOnline())
        val bookLang = mutableState.value?.bookLanguage
        val picked = pickLocalVoice(
            voices = voices,
            bookLanguage = bookLang,
            savedByLanguage = settings?.localTtsVoicesByLanguage.orEmpty(),
            deviceLanguage = defaultLocaleTag(),
        ) ?: return null
        val speed = settings?.localTtsSpeed?.coerceIn(MinSpeed, MaxSpeed) ?: DefaultLocalTtsSpeed
        return ResolvedTtsConfig(picked.providerId, picked, speed, voices)
    }

    private suspend fun resolveServerConfig(bookId: BookId): ResolvedTtsConfig? {
        val voices = (repository.voices() as? ApiResult.Success)?.value.orEmpty()
        if (voices.isEmpty()) return null
        val prefs = (repository.bookPreferences(bookId) as? ApiResult.Success)?.value
        val matched = pickServerVoice(voices, prefs?.voiceId, defaultLocaleTag())
        val providerId = prefs?.providerId?.takeIf { matched.providerId == it } ?: matched.providerId
        val speed = prefs?.speed?.coerceIn(MinSpeed, MaxSpeed) ?: DefaultSpeed
        return ResolvedTtsConfig(providerId, matched, speed, voices)
    }

    private fun acquireLocalEpub(request: TtsStartRequest) {
        releaseLocalEpub()
        if (request.cacheKey != null) {
            readerCache?.hold(request.cacheKey)
            heldCacheKey = request.cacheKey
        }
        if (request.epubPath != null) {
            localChapterSource = LocalEpubChapterSource(request.epubPath, io = localIoDispatcher)
        }
    }

    private fun releaseLocalEpub() {
        localChapterSource?.close()
        localChapterSource = null
        heldCacheKey?.let { key ->
            readerCache?.release(key)
            heldCacheKey = null
        }
    }

    private fun restartIfActive(status: TtsStatus) {
        when (status) {
            TtsStatus.Playing, TtsStatus.Loading -> retry()
            TtsStatus.Paused -> clipStale = true
            TtsStatus.Error -> Unit
        }
    }

    private fun putCache(key: ClipCacheKey, audio: TtsCaptionedAudio) {
        clipCache.remove(key)
        clipCache[key] = audio
        while (clipCache.size > MaxCachedClips) {
            val eldest = clipCache.keys.firstOrNull() ?: break
            clipCache.remove(eldest)
        }
    }

    private fun stopPreviews() {
        previewJob?.cancel()
        previewJob = null
        engine.stopPreview()
        localEngine.stopPreview()
    }

    private fun cancelAuxJobs() {
        voicesJob?.cancel()
        voicesJob = null
        saveVoiceJob?.cancel()
        saveVoiceJob = null
        saveSpeedJob?.cancel()
        saveSpeedJob = null
        stopPreviews()
    }

    private fun clearResumePosition() {
        resumeLocalCharOffset = 0
        resumeWordIndex = null
    }

    private fun resetPlayback() {
        playbackGeneration++
        clipStale = false
        cancelJobs()
        engine.stop()
        localEngine.stop()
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
