package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.IosPlaybackSnapshot
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.audio.settings.PlayerSettings
import app.tfdn.lirelle.core.audio.settings.toValidSpeed
import app.tfdn.lirelle.core.audio.timer.ResumeRewind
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okio.IOException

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
    private var pausedAtMs: Long? = null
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
        loadJob?.cancel()
        loadJob = null
        val sameBookReady = activePlaylist?.bookId == bookId && !mutableSnapshot.value.extras.loadFailed
        if (sameBookReady && !fromStart) {
            mutableSnapshot.update { it.copy(extras = it.extras.copy(loading = false)) }
            if (mutableSnapshot.value.ended) {
                scope.launch { seekBookTime(0L, autoPlay = play) }
            } else if (play) {
                setPlaying(true)
            }
            return
        }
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
            if (desiredPlaying) pausedAtMs = stores.monotonicClock.nowMillis()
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
            mutableSnapshot.value.ended -> {
                pausedAtMs = null
                scope.launch { seekBookTime(0L, autoPlay = true) }
            }
            mutableSnapshot.value.error -> {
                pausedAtMs = null
                scope.launch {
                    val req = resolveAssetRequest(sources, playlist, currentAssetIndex)
                    loadAsset(playlist, currentAssetIndex, currentAssetPositionMs, autoPlay = true, req)
                }
            }
            else -> {
                val sleepResume = sleepTimer.consumeResumePoint()
                val pausedAt = pausedAtMs
                pausedAtMs = null
                val rewindTarget = when {
                    sleepResume != null -> sleepResume
                    pausedAt != null && settings.rewindOnResume -> {
                        val nowBookTime = currentBookTimeMs
                        val pausedFor = (stores.monotonicClock.nowMillis() - pausedAt).coerceAtLeast(0L)
                        ResumeRewind.resumeAt(nowBookTime, pausedFor, enabled = true)
                            .takeIf { it != nowBookTime }
                    }
                    else -> null
                }
                if (rewindTarget != null) {
                    scope.launch { seekBookTime(rewindTarget, autoPlay = true) }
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
        pausedAtMs = null
        sleepTimer.consumeResumePoint()
        sleepTimer.moved(playlist.chapterEndOrNever(chapterIndex))

        val loadedOk = if (target.assetIndex != currentAssetIndex || mutableSnapshot.value.error) {
            val req = resolveAssetRequest(sources, playlist, target.assetIndex)
            loadAsset(playlist, target.assetIndex, target.positionMs, autoPlay = playAfter, req)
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
        if (state.hasFailed) desiredPlaying = false
        val bookTimeMs = playlist.bookTimeOf(currentAssetIndex, state.positionMs)
        val chapterIndex = bookTimeMs?.let(playlist::chapterIndexAt)
        val pausedBySleep = state.isPlaying && !state.hasFailed &&
            tickSleepAndPosition(playlist, bookTimeMs, chapterIndex, state.positionMs, sleepTimer, engine, stores)
        if (pausedBySleep) {
            setPlaying(false)
            return
        }
        val playingNow = desiredPlaying && !state.hasFailed
        mutableSnapshot.update {
            applyEngineSnapshot(it, playlist, bookTimeMs, chapterIndex, state, playingNow, activeSpeed, sleepTimer)
        }
        if (bookTimeMs != null) {
            val rate = if (playingNow && !state.isBuffering) activeSpeed else 0f
            publishNowPlaying(engine, playlist, mutableSnapshot.value, rate, artworkBytes)
        }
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
        pausedAtMs = null
        mutableSnapshot.value = SessionSnapshot()
        reportServiceRunning(false)
    }

    private suspend fun activatePreparedBook(prepared: PreparedBook, play: Boolean) {
        val playlist = prepared.playlist
        activePlaylist?.takeIf { it.bookId != playlist.bookId }?.let { previous ->
            engine.pause()
            flushPosition(stores, previous, currentBookTimeMs)
        }
        heldBookId?.let(sources.holds::release)
        sources.holds.hold(playlist.bookId)
        heldBookId = playlist.bookId

        // Resolve stream auth before committing activePlaylist so outgoing ticks cannot leak into the new book.
        val initialRequest = resolveAssetRequest(sources, playlist, prepared.assetPos.assetIndex)

        sleepTimer.cancel()
        pausedAtMs = null
        artworkJob?.cancel()
        artworkJob = null
        artworkBytes = null
        engine.setVolume(FullVolume)
        activePlaylist = playlist
        activeSpeed = prepared.speed
        desiredPlaying = play
        engine.setRate(prepared.speed)
        activateSession(engine, settings, this)

        val loadedOk = loadAsset(
            playlist = playlist,
            assetIndex = prepared.assetPos.assetIndex,
            positionMs = prepared.assetPos.positionMs,
            autoPlay = play,
            request = initialRequest,
        )
        val chapterIndex = playlist.chapterIndexAt(prepared.startBookTimeMs)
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
            positionMs = playlist.chapterElapsedMs(chapterIndex, prepared.startBookTimeMs),
            playWhenReady = play && loadedOk,
            buffering = play && loadedOk,
            ended = false,
            speed = prepared.speed,
            error = !loadedOk,
        )
        publishNowPlaying(engine, playlist, mutableSnapshot.value, if (play && loadedOk) activeSpeed else 0f, null)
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

    private fun loadAsset(
        playlist: IosAudioPlaylist,
        assetIndex: Int,
        positionMs: Long,
        autoPlay: Boolean,
        request: IosStreamRequest?,
    ): Boolean {
        currentAssetIndex = assetIndex
        currentAssetPositionMs = positionMs
        desiredPlaying = autoPlay && request != null
        val ok = request != null && engine.load(request, positionMs, autoPlay) { onAssetEnded(playlist, assetIndex) }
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
            scope.launch {
                val req = resolveAssetRequest(sources, playlist, nextIndex)
                loadAsset(playlist, nextIndex, 0L, autoPlay = true, req)
            }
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
    val manifest = resolveManifest(sources, bookId, manifestResult)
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

@Suppress("LongParameterList")
private fun applyEngineSnapshot(
    current: SessionSnapshot,
    playlist: IosAudioPlaylist,
    bookTimeMs: Long?,
    chapterIndex: Int?,
    state: IosPlaybackSnapshot,
    playingNow: Boolean,
    activeSpeed: Float,
    sleepTimer: SleepTimer,
): SessionSnapshot {
    val resolvedChapter = chapterIndex ?: current.chapterIndex
    val resolvedPos = if (bookTimeMs != null && chapterIndex != null) {
        playlist.chapterElapsedMs(chapterIndex, bookTimeMs)
    } else {
        current.positionMs
    }
    return current.copy(
        chapterIndex = resolvedChapter,
        positionMs = resolvedPos,
        playWhenReady = playingNow,
        buffering = state.isBuffering,
        speed = activeSpeed,
        error = state.hasFailed,
        extras = current.extras.copy(sleep = sleepTimer.state.value),
    )
}

@Suppress("LongParameterList")
private suspend fun tickSleepAndPosition(
    playlist: IosAudioPlaylist,
    bookTimeMs: Long?,
    chapterIndex: Int?,
    fallbackPositionMs: Long,
    sleepTimer: SleepTimer,
    engine: IosPlaybackEngine,
    stores: IosPlayerStores,
): Boolean {
    val chapterEnd = chapterIndex?.let(playlist::chapterEndOrNever) ?: Long.MAX_VALUE
    val tick = sleepTimer.onTick(bookTimeMs ?: fallbackPositionMs, chapterEnd)
    engine.setVolume(tick.volume)
    if (tick.pauseNow) return true
    if (bookTimeMs != null) {
        val tickedAt = stores.positionWriter.now()
        playlist.localPlayback(bookTimeMs, stores.clock.now())?.let { local ->
            stores.positionWriter.onTick(local, tickedAt)
        }
    }
    return false
}

private suspend fun resolveManifest(
    sources: IosPlayerSources,
    bookId: BookId,
    manifestResult: ApiResult<AudioManifest>,
): AudioManifest? {
    val served = (manifestResult as? ApiResult.Success)?.value
        ?: return takeIfKeptFallback(manifestResult) { sources.kept.manifest(bookId) }
    val localKept = sources.kept.manifest(bookId)?.takeIf { kept ->
        kept.assets.isNotEmpty() && kept.assets.all { asset ->
            sources.audio.assetUrl(bookId, asset.assetId)?.let(sources.downloaded::audio) != null
        }
    }
    return if (localKept != null && localKept.contentVersion != served.contentVersion) localKept else served
}

private suspend fun resolveAssetRequest(
    sources: IosPlayerSources,
    playlist: IosAudioPlaylist,
    assetIndex: Int,
): IosStreamRequest? {
    val asset = playlist.assets.getOrNull(assetIndex) ?: return null
    val rawUrl = sources.audio.assetUrl(playlist.bookId, asset.assetId) ?: return null
    return try {
        resolveStreamRequest(
            rawUrl = rawUrl,
            downloaded = sources.downloaded,
            userAgent = sources.userAgent,
            authorizer = sources.authorizer,
            format = asset.format,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IOException) {
        null
    } catch (_: kotlinx.io.IOException) {
        null
    }
}

private suspend inline fun <T> takeIfKeptFallback(
    result: ApiResult<T>,
    fallback: suspend () -> T?,
): T? = if (result is ApiResult.Failure && result.error.usesKeptCopy) fallback() else null
