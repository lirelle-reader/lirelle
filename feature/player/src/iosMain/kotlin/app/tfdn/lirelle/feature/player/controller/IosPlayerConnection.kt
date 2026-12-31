package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.narration.NarrationCursor
import app.tfdn.lirelle.core.audio.narration.NarrationPositionWriter
import app.tfdn.lirelle.core.audio.narration.ReadAlongMapStore
import app.tfdn.lirelle.core.audio.position.ListeningConflicts
import app.tfdn.lirelle.core.audio.position.PlaybackOutbox
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.position.PositionWriter
import app.tfdn.lirelle.core.audio.settings.PlayerSettingsStore
import app.tfdn.lirelle.core.downloads.offline.KeptBookData
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.MonotonicClock
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.library.offline.BookHolds
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.reader.sync.NarrationStore
import app.tfdn.lirelle.core.session.profile.ProfileLife
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.feature.player.nextSpeedShortcut
import app.tfdn.lirelle.feature.player.service.PlaybackServiceRunning
import app.tfdn.lirelle.feature.player.service.PlayerCommand
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val MillisPerSecond = 1_000L

/** Repository, offline storage, and network dependencies for [IosPlayerConnection]. */
class IosPlayerSources @Inject constructor(
    val library: LibraryRepository,
    val audio: AudioRepository,
    val readAlong: ReadAlongRepository,
    val reader: ReaderRepository,
    val kept: KeptBookData,
    val downloaded: DownloadedFiles,
    val holds: BookHolds,
    val userAgent: UserAgent,
    val authorizer: IosSessionAuthorizer,
)

/** Read-Along narration map, position, and cursor dependencies for [IosPlayerConnection]. */
class IosNarrationStores @Inject constructor(
    val maps: ReadAlongMapStore,
    val narrations: NarrationStore,
    val positionWriter: NarrationPositionWriter,
    val cursor: NarrationCursor,
)

/** Position persistence, narration sync, settings, and clock dependencies for [IosPlayerConnection]. */
class IosPlayerStores @Inject constructor(
    val playbackStore: PlaybackStore,
    val playbackOutbox: PlaybackOutbox,
    val conflicts: ListeningConflicts,
    val positionWriter: PositionWriter,
    val narration: IosNarrationStores,
    val settings: PlayerSettingsStore,
    val clock: Clock,
    val monotonicClock: MonotonicClock,
)

/**
 * In-process iOS [PlayerConnection] backed by `AVPlayer`, `AVAudioSession`, and `MPNowPlayingInfoCenter`.
 *
 * One instance per open profile ([ProfileScope]); released cleanly via [release] when the profile closes.
 */
@SingleIn(ProfileScope::class)
class IosPlayerConnection internal constructor(
    private val sources: IosPlayerSources,
    stores: IosPlayerStores,
    private val engine: IosPlaybackEngine,
    private val scope: CoroutineScope,
    reportServiceRunning: (Boolean) -> Unit = PlaybackServiceRunning::set,
) : PlayerConnection {

    @Inject
    constructor(
        sources: IosPlayerSources,
        stores: IosPlayerStores,
        @ProfileLife profileLife: CoroutineScope,
    ) : this(
        sources = sources,
        stores = stores,
        engine = DefaultIosPlaybackEngine(sources.userAgent, sources.authorizer),
        scope = CoroutineScope(
            profileLife.coroutineContext +
                SupervisorJob(profileLife.coroutineContext[Job]) +
                Dispatchers.Main.immediate,
        ),
    )

    private val mutableSnapshot = MutableStateFlow(SessionSnapshot())
    override val snapshot: StateFlow<SessionSnapshot> = mutableSnapshot.asStateFlow()

    override val connected: StateFlow<Boolean> = MutableStateFlow(true)

    /**
     * Synchronous hook invoked before audiobook or read-along playback starts or resumes, so
     * mutually exclusive audio engines (such as EPUB TTS) can stop and release Now Playing commands
     * before [IosPlaybackSession] binds its own.
     */
    internal var onBeforePlaybackStart: (() -> Unit)? = null

    private val session = IosPlaybackSession(
        sources = sources,
        stores = stores,
        engine = engine,
        scope = scope,
        mutableSnapshot = mutableSnapshot,
        reportServiceRunning = reportServiceRunning,
    )

    init {
        scope.launch { stores.settings.settings.collect { session.settings = it } }
        scope.launch { engine.state.collect(session::onEngineState) }
    }

    override fun send(command: PlayerCommand) {
        when (command) {
            is PlayerCommand.LoadBook -> {
                onBeforePlaybackStart?.invoke()
                session.load(command)
            }
            is PlayerCommand.LoadNarration -> {
                onBeforePlaybackStart?.invoke()
                session.load(command)
            }
            is PlayerCommand.SeekBookTime -> scope.launch { session.seekBookTime(command.bookTimeMs) }
            PlayerCommand.Back -> session.skipOrJump(deltaMs = -session.settings.backSeconds * MillisPerSecond)
            PlayerCommand.Forward -> session.skipOrJump(deltaMs = session.settings.forwardSeconds * MillisPerSecond)
            PlayerCommand.PreviousChapter -> session.skipOrJump(nextChapter = false)
            PlayerCommand.NextChapter -> session.skipOrJump(nextChapter = true)
            PlayerCommand.PreviousSentence -> session.skipOrJump(nextSentence = false)
            PlayerCommand.NextSentence -> session.skipOrJump(nextSentence = true)
            PlayerCommand.CloseBook -> clear()
            else -> handleSecondaryCommand(command)
        }
    }

    override fun playPause() {
        val next = !session.isPlayingDesired
        if (next) onBeforePlaybackStart?.invoke()
        session.setPlaying(next)
    }

    override fun setPlaying(playing: Boolean) {
        if (playing) onBeforePlaybackStart?.invoke()
        session.setPlaying(playing)
    }

    override fun seekTo(chapterIndex: Int, positionMs: Long) {
        val chapterStart = session.chapters.getOrNull(chapterIndex)?.startMs ?: 0L
        scope.launch { session.seekBookTime(chapterStart + positionMs.coerceAtLeast(0L)) }
    }

    override fun clear() {
        scope.launch { session.reset(closeEngine = false, flushSync = false) }
    }

    /** Fetches cover artwork bytes for system Now Playing surfaces (offline cover first, then URL). */
    internal suspend fun fetchArtwork(bookId: BookId, coverUrl: String?): ByteArray? {
        val localCover = sources.kept.coverFile(bookId)?.toString()
        val remoteUrl = coverUrl?.takeIf { it.isNotBlank() }
        val localBytes = localCover?.let { engine.fetchArtwork(it) }
        return localBytes ?: remoteUrl?.let { engine.fetchArtwork(it) }
    }

    /** Stops playback, flushes current position, releases holds, and cancels coroutines when the profile closes. */
    suspend fun release() {
        session.reset(closeEngine = true, flushSync = true)
        scope.cancel()
    }

    private fun handleSecondaryCommand(command: PlayerCommand) {
        when (command) {
            is PlayerCommand.SetSpeed -> session.updateSpeedOrSleep(speed = command.speed)
            PlayerCommand.NextSpeed -> session.updateSpeedOrSleep(speed = nextSpeedShortcut(session.currentSpeed))
            is PlayerCommand.StartSleep -> session.updateSpeedOrSleep(sleepChoice = command.choice)
            PlayerCommand.ExtendSleep -> session.updateSpeedOrSleep(extend = true)
            PlayerCommand.CancelSleep -> session.updateSpeedOrSleep(cancel = true)
            PlayerCommand.ListenToNext -> {
                val nextId = mutableSnapshot.value.extras.finished?.nextVolume?.bookId ?: return
                onBeforePlaybackStart?.invoke()
                session.load(PlayerCommand.LoadBook(nextId, fromStart = false, play = true))
            }
            else -> Unit
        }
    }
}
