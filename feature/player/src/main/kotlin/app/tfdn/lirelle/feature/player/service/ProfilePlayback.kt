@file:OptIn(UnstableApi::class)

package app.tfdn.lirelle.feature.player.service

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import app.tfdn.lirelle.core.audio.timer.SleepTimer
import app.tfdn.lirelle.core.session.profile.OpenEntry
import app.tfdn.lirelle.feature.player.car.CarAsks
import app.tfdn.lirelle.feature.player.car.CarBrowser
import app.tfdn.lirelle.feature.player.car.CarCovers
import app.tfdn.lirelle.feature.player.car.CarIds
import app.tfdn.lirelle.feature.player.car.CarItems
import app.tfdn.lirelle.feature.player.car.CarPlace
import app.tfdn.lirelle.feature.player.car.NoticeAsLine
import app.tfdn.lirelle.feature.player.car.PlayingCover
import app.tfdn.lirelle.feature.player.car.refreshCars
import app.tfdn.lirelle.feature.player.di.PlayerProfileEntry
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Empty placeholder player swapped into the [MediaLibrarySession] during the brief moment between one profile
 * closing and the next opening, so the old profile's [ExoPlayer] (and audio cache) can be released immediately
 * without releasing the session itself.
 */
@OptIn(UnstableApi::class)
internal class IdlePlayer(looper: Looper) : SimpleBasePlayer(looper) {
    override fun getState(): State = State.Builder().build()
}

/**
 * [BitmapLoader] held by the long-lived [MediaLibrarySession], delegating to whichever [ProfilePlayback] is
 * currently active so covers always load through the active profile's authenticated client.
 */
@OptIn(UnstableApi::class)
internal class DelegatingBitmapLoader(private val current: () -> BitmapLoader?) : BitmapLoader {
    override fun supportsMimeType(mimeType: String): Boolean = current()?.supportsMimeType(mimeType) ?: false

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        current()?.decodeBitmap(data) ?: Futures.immediateFailedFuture(IllegalStateException("No active profile"))

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        current()?.loadBitmap(uri) ?: Futures.immediateFailedFuture(IllegalStateException("No active profile"))
}

/**
 * All playback objects belonging to a single open profile. Strictly scoped to [open]: when [open] closes,
 * [leave] stops playback, hands the last writes to [lasting], releases [engine] and marks
 * [PlaybackShutdown.playerReleased] before the profile finishes closing, leaving no reference behind.
 */
@OptIn(UnstableApi::class)
internal class ProfilePlayback(
    private val service: PlaybackService,
    val open: OpenEntry<PlayerProfileEntry>,
    private val debt: ForegroundDebt,
    private val onExtras: (Bundle) -> Unit,
    private val onButtons: (List<CommandButton>) -> Unit,
    private val onSessionActivity: (LoadedBook?, String) -> Unit,
    private val onTabChanged: (CarPlace.Tab) -> Unit,
    private val onProfileClosed: (ProfilePlayback) -> Unit,
) {
    val parts: PlaybackParts = open.entry.playbackParts()
    val profileId: String get() = open.profileId

    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** For what must be written even as the profile closes: the last position, the last session. */
    val lasting = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ -> })

    private val localEngine: ExoPlayer
    val engine: SwitchablePlayer
    val navigator: BookNavigator
    private val timer: SleepTimer
    val book: BookSession
    val cast: CastBridge
    val browser: CarBrowser
    val asks: CarAsks
    val chapters: ChapterPlayer
    val bitmapLoader: BitmapLoader
    val publisher: SessionPublisher
    val watcher: NetworkWatcher
    private val focus: FocusGuard
    private val shake: ShakeSensor
    private val loop: PlaybackSessionLoop
    private val ticker: NarrationTicker
    private val followers: BookFollowers

    var left: Boolean = false
        private set

    private var resourcesReleased = false

    init {
        parts.shutdown.playerMade()
        localEngine = newPlaybackEngine(service, parts.streams) { parts.network.unmetered }
        engine = SwitchablePlayer(localEngine)
        navigator = BookNavigator(engine)
        timer = SleepTimer(parts.clocks.monotonic)
        val texts = PlayerTexts(service.resources)
        val exactPause = SwitchableExactPause(
            local = EngineExactPause(localEngine, navigator),
            remote = CastExactPause(navigator, engine, main),
            isRemote = { engine.isRemote },
        )
        val sleep = SleepDriver(engine, navigator, timer, exactPause)
        val sources = parts.sources
        val loader = BookLoader(
            sources.audio, sources.library, sources.store, sources.settings, sources::waiting, sources::standing,
            sources.kept, texts::part,
        )
        book = BookSession(
            engine, navigator, loader, sleep, timer, sources.settings, sources::nextVolume,
            parts.clocks.monotonic, main,
        )
        cast = CastBridge(
            context = service,
            switchable = engine,
            navigator = navigator,
            streams = parts.streams,
            settings = sources.settings,
            monotonicMs = parts.clocks.monotonic::nowMillis,
            mainScope = main,
        )
        val carItems = CarItems(service.resources, CarCovers.authority(service.packageName), open.profileId)
        browser = CarBrowser(parts.car.library, carItems, NoticeAsLine(texts.car), main) { left }
        asks = CarAsks(
            parts.car.library, texts.car, main, open.profileId, browser::listedBook, { left },
        ) { parts.lastBooks.get() }
        val carStart = CarBookStart(book, main, whileOpen({ left }, parts.car.start::requestFor), asks::failed)
        val cover = PlayingCover(CarCovers.authority(service.packageName), open.profileId)
        bitmapLoader = cover.loader(parts.streams.sessionCovers(service))
        chapters = ChapterPlayer(engine, navigator, book, carStart) {
            cover.said(it.manifest.bookId, it.artworkUrl)
        }
        publisher = SessionPublisher(texts, chapters, navigator, { if (!left) onExtras(it) }) {
            if (!left) onButtons(it)
        }
        watcher = NetworkWatcher(engine, parts.network.online, main) { !book.playsDownload }.also { it.start() }
        focus = FocusGuard(localEngine, main).also { it.start() }
        shake = ShakeSensor(service, parts.clocks.monotonic, sleep::extend)
        loop = newLoop(sleep).also { it.start() }
        ticker = NarrationTicker(engine, navigator, parts.narration.cursor, main).also { it.start() }
        val activity: (LoadedBook?) -> Unit = { if (!left) onSessionActivity(it, open.profileId) }
        followers = BookFollowers(parts, loop, watcher, ticker, activity, lasting).also { it.attach(book) }
        debt.follow(book)
        engine.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) PlayerNotification.dismissContinue(service)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                publisher.speed = playbackParameters.speed
            }
        })
        watch()
    }

    /** Handles a custom session command, routing Cast commands to [cast] and the rest to [book]. */
    fun handle(command: PlayerCommand) {
        if (left) return
        val narrating = book.extras.value.narrationFileId != null
        if (cast.handle(command, narrating)) return
        if (command is PlayerCommand.LoadNarration) cast.onNarrationStarted()
        if (command == PlayerCommand.CloseBook) cast.close()
        book.handle(command)
    }

    /** Resumes the last book of this profile, or nothing once this profile closed. */
    fun resume(): ListenableFuture<androidx.media3.session.MediaSession.MediaItemsWithStartPosition> =
        resumption(parts.lastBooks.takeUnless { left }, main)

    /** Handles a foreground-start failure by pausing and offering the "tap to continue" notification. */
    fun onForegroundStartNotAllowed() {
        engine.pause()
        if (left) return
        val extras = book.extras.value
        val tap = service.sessionActivity(extras.readerBookId, open.profileId)
        offerToContinue(service, extras.book?.title.orEmpty(), tap)
    }

    /**
     * Closes this profile's book without forgetting it (the profile sleeps and may reopen), swaps the session off
     * [chapters] via [swapOut], and releases [engine] and every profile object at once. The [PlaybackShutdown]
     * callback stays registered so `ProfileGraphs` still joins [lasting]'s pending final writes when it closes
     * the profile.
     */
    fun leave(swapOut: () -> Unit) {
        if (left) return
        left = true
        PlayerNotification.dismissContinue(service)
        followers.profileCloses()
        book.handle(PlayerCommand.CloseBook)
        swapOut()
        releaseResources()
    }

    /** Called on service destruction: unregisters the shutdown callback and releases all profile objects. */
    fun destroy() {
        parts.shutdown.unregister()
        releaseResources()
    }

    /** Releases every profile object on service destruction or after [leave]. Safe to call twice. */
    private fun releaseResources() {
        if (resourcesReleased) return
        resourcesReleased = true
        left = true
        followers.release()
        loop.leave()
        loop.stop()
        ticker.follow(null)
        ticker.stop()
        watcher.stop()
        focus.stop()
        shake.active = false
        cast.close()
        localEngine.release()
        parts.shutdown.playerReleased()
        main.cancel()
    }

    private fun newLoop(sleep: SleepDriver): PlaybackSessionLoop {
        val sessions = ListeningSessions(parts.clocks.sessions::create) { bookId, fileId, report ->
            lasting.launch { parts.listening.sessions.send(bookId, fileId, report) }
        }
        val events = object : PlaybackSessionLoop.Events {
            override fun onTick() {
                publisher.refresh()
                val enabled = publisher.settings.shakeToExtend
                shake.active = ShakeDetector.shouldListen(enabled, timer.inLastMinute, engine.isPlaying)
            }

            override fun onPaused() {
                book.onPaused()
                shake.active = false
            }

            override fun onFinished() = book.onFinished()
        }
        return PlaybackSessionLoop(
            engine, navigator, sleep, sessions, lasting, events,
            heldForNetwork = { watcher.willResume },
        )
    }

    private fun watch() {
        val kept = parts.shutdown.register {
            withContext(Dispatchers.Main) { onProfileClosed(this@ProfilePlayback) }
            lasting.joinLaunched()
        }
        if (!kept) onProfileClosed(this)
        main.launch {
            open.open.first { !it }
            onProfileClosed(this@ProfilePlayback)
        }
        main.launch {
            combine(book.extras, timer.state, watcher.reason, cast.extras) { extras, sleeping, reason, castState ->
                if (extras.narrationFileId != null && (castState.isConnected || castState.isConnecting)) {
                    cast.onNarrationStarted()
                }
                extras.copy(
                    sleep = sleeping,
                    offline = reason == NetworkPause.NoConnection,
                    unreachable = reason == NetworkPause.ServerUnreachable,
                    cast = castState,
                )
            }.collect(publisher::publish)
        }
        main.launch { parts.sources.settings.settings.collect { publisher.settings = it } }
        main.refreshCars(parts.network.waitsForSignIn, parts.network.online, parts.car.library.keptAudio) {
            if (!left) onTabChanged(it)
        }
        main.launch {
            parts.sources.syncEvents.manifestChanges.collect { id ->
                val extras = book.extras.value
                if (extras.book?.id != id || extras.narrationFileId != null) return@collect
                if (followers.playsKept(id)) return@collect
                book.load(id, fromStart = false, play = engine.playWhenReady, at = navigator.bookTimeMs())
            }
        }
    }
}
