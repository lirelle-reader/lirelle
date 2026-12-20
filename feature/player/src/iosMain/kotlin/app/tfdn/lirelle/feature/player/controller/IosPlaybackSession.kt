package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.IosPlaybackSnapshot
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.audio.settings.PlayerSettings
import app.tfdn.lirelle.core.audio.settings.toValidSpeed
import app.tfdn.lirelle.core.audio.timer.SleepChoice
import app.tfdn.lirelle.core.audio.timer.SleepTimer
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.usesKeptCopy
import app.tfdn.lirelle.feature.player.service.FinishedBook
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MillisPerSecond = 1_000L
private const val FullVolume = 1f

private data class PreparedBook(
    val playlist: IosAudioPlaylist,
    val startBookTimeMs: Long,
    val assetPos: IosAssetPosition,
    val speed: Float,
)

/**
 * Stateful playback session coordinator for [IosPlayerConnection]: owns the loaded [IosAudioPlaylist],
 * multi-asset transitions, sleep timer ticks, position flushing, and `NowPlaying` updates.
 */
internal class IosPlaybackSession(
    private val sources: IosPlayerSources,
    private val stores: IosPlayerStores,
    private val engine: IosPlaybackEngine,
    private val scope: CoroutineScope,
    private val mutableSnapshot: MutableStateFlow<SessionSnapshot>,
    private val reportServiceRunning: (Boolean) -> Unit,
) {
    private val sleepTimer = SleepTimer(stores.monotonicClock)
    private var activePlaylist: IosAudioPlaylist? = null
    private var currentAssetIndex: Int = 0
    private var currentAssetPositionMs: Long = 0L
    private var activeSpeed: Float = 1f
    private var desiredPlaying: Boolean = false
    private var heldBookId: BookId? = null
    private var artworkBytes: ByteArray? = null
    private var artworkJob: Job? = null
    private var loadJob: Job? = null
    private var nextVolumeJob: Job? = null

    val isPlayingDesired: Boolean get() = desiredPlaying
    val currentSpeed: Float get() = activeSpeed
    val chapters: List<SessionChapter> get() = activePlaylist?.chapters.orEmpty()
    val currentChapterIndex: Int get() = mutableSnapshot.value.chapterIndex
    var settings: PlayerSettings = PlayerSettings()
        set(updated) {
            val skipChanged = updated.backSeconds != field.backSeconds ||
                updated.forwardSeconds != field.forwardSeconds
            field = updated
            if (skipChanged && activePlaylist != null) {
                activateSession(engine, field, this)
            }
        }
    private val currentBookTimeMs: Long
        get() = activePlaylist?.bookTimeOf(currentAssetIndex, currentAssetPositionMs)
            ?: mutableSnapshot.value.bookTimeMs

    fun loadBook(bookId: BookId, fromStart: Boolean, play: Boolean) {
        reportServiceRunning(true)
        val sameBookReady = activePlaylist?.bookId == bookId && !mutableSnapshot.value.extras.loadFailed
        if (sameBookReady && !fromStart) {
            if (mutableSnapshot.value.ended) {
                scope.launch { seekBookTime(0L, autoPlay = play) }
            } else if (play) {
                setPlaying(true)
            }
            return
        }
        loadJob?.cancel()
        nextVolumeJob?.cancel()
        mutableSnapshot.update { it.copy(extras = it.extras.copy(loading = true, loadFailed = false)) }
        loadJob = scope.launch {
            val prepared = prepareBook(sources, stores, bookId, fromStart)
            if (prepared == null) {
                mutableSnapshot.update { it.copy(extras = it.extras.copy(loading = false, loadFailed = true)) }
                return@launch
            }
            activatePreparedBook(prepared, play)
        }
    }

    fun setPlaying(playing: Boolean) {
        val playlist = activePlaylist ?: return
        if (!playing) {
            desiredPlaying = false
            engine.pause()
            engine.setVolume(FullVolume)
            mutableSnapshot.update {
                it.copy(
                    playWhenReady = false,
                    buffering = false,
                    extras = it.extras.copy(sleep = sleepTimer.state.value),
                )
            }
            publishNowPlaying(engine, playlist, mutableSnapshot.value, playbackRate = 0f, artworkBytes)
            val bookTimeMs = currentBookTimeMs
            scope.launch { flushPosition(stores, playlist, bookTimeMs) }
            return
        }
        when {
            mutableSnapshot.value.ended -> scope.launch { seekBookTime(0L, autoPlay = true) }
            mutableSnapshot.value.error -> scope.launch {
                loadAsset(playlist, currentAssetIndex, currentAssetPositionMs, autoPlay = true)
            }
            else -> {
                val sleepResume = sleepTimer.consumeResumePoint()
                if (sleepResume != null) {
                    scope.launch { seekBookTime(sleepResume, autoPlay = true) }
                    return
                }
                desiredPlaying = true
                engine.setVolume(FullVolume)
                engine.play()
                mutableSnapshot.update { it.copy(playWhenReady = true, error = false) }
                publishNowPlaying(engine, playlist, mutableSnapshot.value, playbackRate = activeSpeed, artworkBytes)
            }
        }
    }

    suspend fun seekBookTime(bookTimeMs: Long, autoPlay: Boolean? = null) {
        val playlist = activePlaylist ?: return
        val clamped = playlist.clampBookTime(bookTimeMs)
        val target = playlist.assetPositionOf(clamped) ?: return
        val playAfter = autoPlay ?: desiredPlaying
        val chapterIndex = playlist.chapterIndexAt(clamped)
        val chapterElapsed = playlist.chapterElapsedMs(chapterIndex, clamped)
        sleepTimer.moved(playlist.chapterEndOrNever(chapterIndex))

        val loadedOk = if (target.assetIndex != currentAssetIndex || mutableSnapshot.value.error) {
            loadAsset(playlist, target.assetIndex, target.positionMs, autoPlay = playAfter)
        } else {
            currentAssetPositionMs = target.positionMs
            engine.seekTo(target.positionMs)
            if (playAfter && !desiredPlaying) {
                desiredPlaying = true
                engine.play()
            }
            true
        }

        mutableSnapshot.update {
            it.copy(
                chapterIndex = chapterIndex,
                positionMs = chapterElapsed,
                playWhenReady = playAfter && loadedOk,
                ended = false,
                error = !loadedOk,
                extras = it.extras.copy(finished = null, sleep = sleepTimer.state.value),
            )
        }
        val rate = if (playAfter && loadedOk) activeSpeed else 0f
        publishNowPlaying(engine, playlist, mutableSnapshot.value, playbackRate = rate, artworkBytes)
        flushPosition(stores, playlist, clamped)
    }

    fun skipOrJump(deltaMs: Long? = null, nextChapter: Boolean? = null, chapterOffsetMs: Long? = null) {
        val playlist = activePlaylist ?: return
        val now = currentBookTimeMs
        val target = when {
            deltaMs != null -> now + deltaMs
            chapterOffsetMs != null -> {
                val chapterStart = playlist.chapters.getOrNull(currentChapterIndex)?.startMs ?: 0L
                chapterStart + chapterOffsetMs.coerceAtLeast(0L)
            }
            nextChapter == true -> playlist.nextChapterTarget(now) ?: return
            nextChapter == false -> playlist.previousChapterTarget(now)
            else -> return
        }
        scope.launch { seekBookTime(target) }
    }

    fun updateSpeedOrSleep(
        speed: Float? = null,
        sleepChoice: SleepChoice? = null,
        extend: Boolean = false,
        cancel: Boolean = false,
    ) {
        if (speed != null) {
            val valid = speed.toValidSpeed()
            activeSpeed = valid
            engine.setRate(valid)
            mutableSnapshot.update { it.copy(speed = valid) }
            activePlaylist?.let { playlist ->
                val snap = mutableSnapshot.value
                val rate = if (snap.playWhenReady) valid else 0f
                publishNowPlaying(engine, playlist, snap, playbackRate = rate, artworkBytes)
                scope.launch { stores.settings.setSpeed(playlist.bookId, valid) }
            }
            return
        }
        val playlist = activePlaylist
        when {
            sleepChoice != null && playlist != null -> {
                val now = currentBookTimeMs
                val chapterIndex = playlist.chapterIndexAt(now)
                sleepTimer.start(
                    sleepChoice,
                    now,
                    playlist.chapterEndOrNever(chapterIndex),
                    fade = settings.sleepFade,
                )
                mutableSnapshot.update { it.copy(extras = it.extras.copy(sleep = sleepTimer.state.value)) }
                scope.launch { stores.settings.update { it.copy(lastSleepChoice = sleepChoice) } }
            }
            extend -> {
                sleepTimer.extend()
                engine.setVolume(FullVolume)
                mutableSnapshot.update { it.copy(extras = it.extras.copy(sleep = sleepTimer.state.value)) }
            }
            cancel -> {
                sleepTimer.cancel()
                engine.setVolume(FullVolume)
                mutableSnapshot.update { it.copy(extras = it.extras.copy(sleep = null)) }
            }
        }
    }

    suspend fun onEngineState(state: IosPlaybackSnapshot) {
        val playlist = activePlaylist ?: return
        if (!state.isLoaded || mutableSnapshot.value.ended) return
        currentAssetPositionMs = state.positionMs
        val bookTimeMs = playlist.bookTimeOf(currentAssetIndex, state.positionMs) ?: return
        val chapterIndex = playlist.chapterIndexAt(bookTimeMs)
        val chapterElapsed = playlist.chapterElapsedMs(chapterIndex, bookTimeMs)

        if (state.isPlaying && !state.hasFailed) {
            val tick = sleepTimer.onTick(bookTimeMs, playlist.chapterEndOrNever(chapterIndex))
            engine.setVolume(tick.volume)
            if (tick.pauseNow) {
                setPlaying(false)
                return
            }
            val tickedAt = stores.positionWriter.now()
            playlist.localPlayback(bookTimeMs, stores.clock.now())?.let { local ->
                stores.positionWriter.onTick(local, tickedAt)
            }
        }

        val playingNow = desiredPlaying && !state.hasFailed
        mutableSnapshot.update {
            it.copy(
                chapterIndex = chapterIndex,
                positionMs = chapterElapsed,
                playWhenReady = playingNow,
                buffering = state.isBuffering,
                speed = activeSpeed,
                error = state.hasFailed,
                extras = it.extras.copy(sleep = sleepTimer.state.value),
            )
        }
        publishNowPlaying(
            engine = engine,
            playlist = playlist,
            snapshot = mutableSnapshot.value,
            playbackRate = if (playingNow && !state.isBuffering) activeSpeed else 0f,
            artworkBytes = artworkBytes,
        )
    }

    suspend fun reset(closeEngine: Boolean, flushSync: Boolean) {
        val playlist = activePlaylist
        val bookTimeMs = currentBookTimeMs
        if (playlist != null) {
            if (flushSync) {
                flushPosition(stores, playlist, bookTimeMs)
            } else {
                scope.launch { flushPosition(stores, playlist, bookTimeMs) }
            }
        }
        loadJob?.cancel()
        loadJob = null
        artworkJob?.cancel()
        artworkJob = null
        artworkBytes = null
        nextVolumeJob?.cancel()
        nextVolumeJob = null
        sleepTimer.cancel()
        if (closeEngine) engine.close() else engine.stop()
        heldBookId?.let(sources.holds::release)
        heldBookId = null
        activePlaylist = null
        currentAssetIndex = 0
        currentAssetPositionMs = 0L
        desiredPlaying = false
        mutableSnapshot.value = SessionSnapshot()
        reportServiceRunning(false)
    }

    private suspend fun activatePreparedBook(prepared: PreparedBook, play: Boolean) {
        val playlist = prepared.playlist
        activePlaylist?.let { previous ->
            if (previous.bookId != playlist.bookId) flushPosition(stores, previous, currentBookTimeMs)
        }
        heldBookId?.let(sources.holds::release)
        sources.holds.hold(playlist.bookId)
        heldBookId = playlist.bookId

        sleepTimer.cancel()
        artworkJob?.cancel()
        artworkJob = null
        artworkBytes = null
        engine.setVolume(FullVolume)
        activePlaylist = playlist
        activeSpeed = prepared.speed
        desiredPlaying = play
        engine.setRate(prepared.speed)
        activateSession(engine, settings, this)

        val loadedOk = loadAsset(playlist, prepared.assetPos.assetIndex, prepared.assetPos.positionMs, autoPlay = play)
        val chapterIndex = playlist.chapterIndexAt(prepared.startBookTimeMs)
        val chapterElapsed = playlist.chapterElapsedMs(chapterIndex, prepared.startBookTimeMs)
        mutableSnapshot.value = SessionSnapshot(
            extras = mutableSnapshot.value.extras.copy(
                book = playlist.sessionBook,
                loading = false,
                loadFailed = !loadedOk,
                finished = null,
                sleep = null,
            ),
            chapters = playlist.chapters,
            chapterIndex = chapterIndex,
            positionMs = chapterElapsed,
            playWhenReady = play && loadedOk,
            buffering = play && loadedOk,
            ended = false,
            speed = prepared.speed,
            error = !loadedOk,
        )
        val rate = if (play && loadedOk) activeSpeed else 0f
        publishNowPlaying(engine, playlist, mutableSnapshot.value, playbackRate = rate, artworkBytes)
        val artworkUrl = playlist.sessionBook.artworkUrl ?: playlist.sessionBook.coverUrl
        if (artworkUrl != null) {
            artworkJob = scope.launch {
                val bytes = engine.fetchArtwork(artworkUrl) ?: return@launch
                if (activePlaylist !== playlist) return@launch
                artworkBytes = bytes
                val snap = mutableSnapshot.value
                val liveRate = if (snap.playWhenReady && !snap.buffering) activeSpeed else 0f
                publishNowPlaying(engine, playlist, snap, liveRate, artworkBytes)
            }
        }
    }

    private suspend fun loadAsset(
        playlist: IosAudioPlaylist,
        assetIndex: Int,
        positionMs: Long,
        autoPlay: Boolean,
    ): Boolean {
        val asset = playlist.assets.getOrNull(assetIndex) ?: return false
        val rawUrl = sources.audio.assetUrl(playlist.bookId, asset.assetId) ?: return false
        val request = resolveStreamRequest(
            rawUrl = rawUrl,
            downloaded = sources.downloaded,
            userAgent = sources.userAgent,
            authorizer = sources.authorizer,
            format = asset.format,
        )
        currentAssetIndex = assetIndex
        currentAssetPositionMs = positionMs
        desiredPlaying = autoPlay
        val ok = engine.load(request, positionMs, autoPlay) { onAssetEnded(playlist, assetIndex) }
        if (!ok) {
            desiredPlaying = false
            mutableSnapshot.update { it.copy(playWhenReady = false, buffering = false, error = true) }
        }
        return ok
    }

    private fun onAssetEnded(playlist: IosAudioPlaylist, assetIndex: Int) {
        if (activePlaylist !== playlist || currentAssetIndex != assetIndex) return
        val nextIndex = assetIndex + 1
        if (nextIndex < playlist.assets.size) {
            scope.launch { loadAsset(playlist, nextIndex, 0L, autoPlay = true) }
            return
        }
        desiredPlaying = false
        sleepTimer.cancel()
        artworkJob?.cancel()
        artworkJob = null
        artworkBytes = null
        engine.setVolume(FullVolume)
        val endMs = playlist.timeline.totalMs
        val lastChapter = (playlist.chapters.size - 1).coerceAtLeast(0)
        val elapsed = playlist.chapterElapsedMs(lastChapter, endMs)
        mutableSnapshot.update {
            it.copy(
                chapterIndex = lastChapter,
                positionMs = elapsed,
                playWhenReady = false,
                buffering = false,
                ended = true,
                error = false,
                extras = it.extras.copy(finished = FinishedBook(null), sleep = null),
            )
        }
        publishNowPlaying(engine, playlist, mutableSnapshot.value, playbackRate = 0f, artworkBytes)
        scope.launch { flushPosition(stores, playlist, endMs) }
        val seriesId = playlist.seriesId ?: return
        nextVolumeJob?.cancel()
        nextVolumeJob = scope.launch {
            val next = (sources.audio.nextAudioVolume(seriesId, playlist.bookId) as? ApiResult.Success)?.value
                ?: return@launch
            if (activePlaylist === playlist) {
                mutableSnapshot.update {
                    it.copy(extras = it.extras.copy(finished = it.extras.finished?.copy(nextVolume = next)))
                }
            }
        }
    }

}

private fun activateSession(
    engine: IosPlaybackEngine,
    settings: PlayerSettings,
    session: IosPlaybackSession,
) {
    engine.activate(
        callbacks = AudioSessionCallbacks(
            onPause = { session.setPlaying(false) },
            onResume = { session.setPlaying(true) },
        ),
        remoteHandlers = RemoteCommandHandlers(
            skipBackwardSeconds = settings.backSeconds,
            skipForwardSeconds = settings.forwardSeconds,
            onPlay = { session.setPlaying(true) },
            onPause = { session.setPlaying(false) },
            onTogglePlayPause = { session.setPlaying(!session.isPlayingDesired) },
            onSkipBackward = { seconds -> session.skipOrJump(deltaMs = -(seconds * MillisPerSecond).roundToLong()) },
            onSkipForward = { seconds -> session.skipOrJump(deltaMs = (seconds * MillisPerSecond).roundToLong()) },
            onSeekToMs = { posMs -> session.skipOrJump(chapterOffsetMs = posMs) },
            onNextChapter = { session.skipOrJump(nextChapter = true) },
            onPreviousChapter = { session.skipOrJump(nextChapter = false) },
        ),
    )
}

private suspend fun prepareBook(
    sources: IosPlayerSources,
    stores: IosPlayerStores,
    bookId: BookId,
    fromStart: Boolean,
): PreparedBook? = coroutineScope {
    val manifestDeferred = async { sources.audio.manifest(bookId) }
    val detailDeferred = async { sources.library.book(bookId) }
    val stateDeferred = if (!fromStart) {
        async { (sources.audio.playbackState(bookId) as? ApiResult.Success)?.value }
    } else {
        null
    }
    val manifestResult = manifestDeferred.await()
    val detailResult = detailDeferred.await()
    val manifest: AudioManifest? = (manifestResult as? ApiResult.Success)?.value
        ?: takeIfKeptFallback(manifestResult) { sources.kept.manifest(bookId) }
    if (manifest == null || manifest.assets.isEmpty()) return@coroutineScope null
    val detail: BookDetail? = (detailResult as? ApiResult.Success)?.value
        ?: takeIfKeptFallback(detailResult) { sources.kept.detail(bookId) }
    val localCover = sources.kept.audioCoverFile(bookId)?.toString()
        ?: sources.kept.coverFile(bookId)?.toString()
    val coverUrl = localCover ?: detail?.audioCover?.url ?: detail?.coverUrl
    val artworkUrl = localCover ?: detail?.audioCover?.thumbnailUrl ?: detail?.coverUrl
    val playlist = IosAudioPlaylist(bookId, manifest, detail, coverUrl, artworkUrl)
    val serverState: PlaybackState? = stateDeferred?.await()
    val resolved = playlist.resolveStart(
        StartResolutionInput(
            fromStart = fromStart,
            kept = stores.playbackStore.get(bookId),
            server = serverState,
            knownVersion = stores.playbackStore.knownVersion(bookId),
            waiting = stores.playbackOutbox.pending().any { it.bookId == bookId },
            standing = bookId in stores.conflicts.standing.value,
            writtenPlaces = stores.playbackStore.writtenPlaces(bookId),
            lastWritten = stores.playbackStore.lastWritten(bookId),
        ),
    )
    resolved.newKnownVersion?.let { stores.playbackStore.setKnownVersion(bookId, it) }
    val speed = (stores.settings.speedOf(bookId) ?: stores.settings.settings.first().lastSpeed).toValidSpeed()
    val assetPos = playlist.assetPositionOf(resolved.bookTimeMs) ?: return@coroutineScope null
    PreparedBook(playlist, resolved.bookTimeMs, assetPos, speed)
}

private suspend fun flushPosition(stores: IosPlayerStores, playlist: IosAudioPlaylist, bookTimeMs: Long) {
    val local = playlist.localPlayback(bookTimeMs, stores.clock.now()) ?: return
    stores.positionWriter.flushNow(local)
}

private fun publishNowPlaying(
    engine: IosPlaybackEngine,
    playlist: IosAudioPlaylist,
    snapshot: SessionSnapshot,
    playbackRate: Float,
    artworkBytes: ByteArray? = null,
) {
    val chapter = playlist.chapters.getOrNull(snapshot.chapterIndex)
    val bookTitle = playlist.sessionBook.title
    val chapterTitle = chapter?.title?.takeIf { it.isNotBlank() && it != bookTitle }
    val author = playlist.sessionBook.authors.joinToString(", ").ifBlank { null }
    val subtitle = listOfNotNull(chapterTitle, author).joinToString(" · ").ifBlank { null }
    engine.updateNowPlaying(
        NowPlayingMetadata(
            title = bookTitle,
            chapterTitle = chapter?.title,
            artist = subtitle,
            durationMs = chapter?.durationMs ?: playlist.timeline.totalMs.takeIf { playlist.timeline.durationsKnown },
            positionMs = snapshot.positionMs,
            playbackRate = playbackRate,
            artworkBytes = artworkBytes,
        ),
    )
}

private suspend inline fun <T> takeIfKeptFallback(
    result: ApiResult<T>,
    fallback: suspend () -> T?,
): T? = if (result is ApiResult.Failure && result.error.usesKeptCopy) fallback() else null
