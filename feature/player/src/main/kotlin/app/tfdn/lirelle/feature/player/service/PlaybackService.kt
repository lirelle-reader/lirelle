@file:OptIn(UnstableApi::class)

package app.tfdn.lirelle.feature.player.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import app.tfdn.lirelle.core.audio.cache.AudioCache
import app.tfdn.lirelle.core.audio.narration.NarrationCursor
import app.tfdn.lirelle.core.audio.narration.NarrationPositionWriter
import app.tfdn.lirelle.core.audio.position.ListeningConflicts
import app.tfdn.lirelle.core.audio.position.ListeningSessionSender
import app.tfdn.lirelle.core.audio.position.PlaybackOutbox
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.position.PlaybackSyncEvents
import app.tfdn.lirelle.core.audio.position.PositionWriter
import app.tfdn.lirelle.core.audio.position.ReadingBaselines
import app.tfdn.lirelle.core.audio.session.ListeningSessionClockFactory
import app.tfdn.lirelle.core.audio.settings.PlayerSettingsStore
import app.tfdn.lirelle.core.audio.timer.SleepTimer
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.MonotonicClock
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.net.ProfileNetwork
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.di.AuthenticatedClient
import app.tfdn.lirelle.core.session.ProfileStore
import app.tfdn.lirelle.core.session.SessionState
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.CurrentProfile
import app.tfdn.lirelle.core.session.profile.OpenEntry
import app.tfdn.lirelle.core.session.profile.OpenProfiles
import app.tfdn.lirelle.core.session.profile.appEntry
import app.tfdn.lirelle.core.session.profile.openEntryOrNull
import app.tfdn.lirelle.feature.player.car.CarControllers
import app.tfdn.lirelle.feature.player.car.CarCovers
import app.tfdn.lirelle.feature.player.car.CarIds
import app.tfdn.lirelle.feature.player.car.CarItems
import app.tfdn.lirelle.feature.player.car.CarLibrary
import app.tfdn.lirelle.feature.player.car.CarNode
import app.tfdn.lirelle.feature.player.car.CarPlace
import app.tfdn.lirelle.feature.player.car.CarProfileBrowser
import app.tfdn.lirelle.feature.player.car.CarProfileSwitcher
import app.tfdn.lirelle.feature.player.car.CarStart
import app.tfdn.lirelle.feature.player.car.CarTexts
import app.tfdn.lirelle.feature.player.car.NoticeAsLine
import app.tfdn.lirelle.feature.player.car.carProfilesOf
import app.tfdn.lirelle.feature.player.car.carSignedOutError
import app.tfdn.lirelle.feature.player.car.isAudioCapable
import app.tfdn.lirelle.feature.player.di.MediaClient
import app.tfdn.lirelle.feature.player.di.PlayerProfileEntry
import com.google.common.util.concurrent.Futures
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/** How long a car-initiated profile switch waits for the new profile to open. */
private const val SwitchTimeoutMillis = 10_000L

/** The clocks of the service: ticks and timers, the time of a position, listening sessions. */
class PlaybackClocks @Inject constructor(
    val monotonic: MonotonicClock,
    val wall: Clock,
    val sessions: ListeningSessionClockFactory,
)

/**
 * Where the audio comes from: the files the downloads keep, else the cache, then the server with the
 * authenticated client, on connections of its own.
 */
class MediaStreams @Inject constructor(
    val cache: AudioCache,
    @param:MediaClient val client: OkHttpClient,
    /** The pages' client, for the session's covers: on the audio's connections, they would wait behind it. */
    @param:AuthenticatedClient val coverClient: OkHttpClient,
    val downloaded: DownloadedFiles,
)

/** Where listening goes: the position (stored, sent every 5 s) and the listening sessions, both queued. */
class ListeningOutput @Inject constructor(val writer: PositionWriter, val sessions: ListeningSessionSender)

/**
 * Where books come from: the server, the device's positions, the settings and the downloads, and the word that
 * a book's files changed on its server.
 */
class BookSources @Inject constructor(
    val audio: AudioRepository,
    val library: LibraryRepository,
    val store: PlaybackStore,
    val settings: PlayerSettingsStore,
    private val outbox: PlaybackOutbox,
    /** The finished reading of each book from before its listening. */
    val baselines: ReadingBaselines,
    private val conflicts: ListeningConflicts,
    /** What the device keeps of the books: a downloaded one plays without the server. */
    val kept: KeptBooks,
    val syncEvents: PlaybackSyncEvents,
) {
    /** Whether a position of [bookId] still waits to be sent. */
    suspend fun waiting(bookId: BookId): Boolean = outbox.pending().any { it.bookId == bookId }

    /** Whether a state written elsewhere stands unanswered against the positions of [bookId]. */
    fun standing(bookId: BookId): Boolean = bookId in conflicts.standing.value

    suspend fun nextVolume(seriesId: SeriesId, bookId: BookId): NextVolume? =
        (audio.nextAudioVolume(seriesId, bookId) as? ApiResult.Success)?.value
}

/**
 * What playing narrations takes: their loader, the writer of their places, and the cursor the reader follows.
 */
class NarrationOutput @Inject constructor(
    val loader: NarrationLoader,
    val writer: NarrationPositionWriter,
    val cursor: NarrationCursor,
)

/**
 * What the car is given of a profile.
 *
 * @property library what it browses.
 * @property start what a book started from it plays, and from where.
 */
class CarParts @Inject constructor(val library: CarLibrary, val start: CarStart)

/** What the playback service is made of, from the objects of the profile it plays for. */
class PlaybackParts @Inject constructor(
    val sources: BookSources,
    val listening: ListeningOutput,
    val clocks: PlaybackClocks,
    val streams: MediaStreams,
    val shutdown: PlaybackShutdown,
    val lastBooks: LastBookStore,
    val narration: NarrationOutput,
    val network: ProfileNetwork,
    val car: CarParts,
)

/** App-scoped dependencies obtained by [PlaybackService] from the application graph. */
@ContributesTo(AppScope::class)
interface PlaybackAppEntry {
    val currentProfile: CurrentProfile
    val openProfiles: OpenProfiles
    val profileStore: ProfileStore
}

/**
 * The app's one player: an ExoPlayer streaming the book's files through the audio cache, shown to the
 * system and to the app's screens as a [MediaSession] of chapters ([ChapterPlayer]). It runs as a media
 * foreground service while playing, so playback goes on with the screen off, in other apps and after the
 * app is swiped away; paused, the notification stays until dismissed.
 *
 * Each profile's playback objects live in a [ProfilePlayback] strictly scoped to its [OpenEntry]. When the
 * user switches profiles (from the phone or from Android Auto), the closing profile's book is saved and its
 * [ProfilePlayback] — including its ExoPlayer and audio cache — is released immediately before the profile
 * finishes closing, while the [MediaLibrarySession] stays alive on an [IdlePlayer] until the next profile
 * opens and replaces it. That keeps Android Auto connected across profile switches. Only when the last profile
 * signs out does the session release and the service end.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    lateinit var profile: CurrentProfile

    lateinit var openProfiles: OpenProfiles

    lateinit var profileStore: ProfileStore

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The active profile's playback objects; null before a profile opens, during a switch, or once signed out. */
    private var active: ProfilePlayback? = null

    /** Publishes the active profile id so a car-initiated switch can await activation. */
    private val activeProfileId = MutableStateFlow<String?>(null)

    /** Long-lived session shared across profile switches and signed-out car binds; null only before [onCreate]. */
    private var session: SessionHold? = null

    /** Placeholder player used while signed out or swapping between profiles so ExoPlayer can be released at once. */
    private var idlePlayer: IdlePlayer? = null

    /** True once the service is destroyed. */
    private var ended = false

    /** Whether the system delivered a start: a service that was only bound has nothing to stop. */
    private var startSeen = false

    /** Made with the service, not with its profile: a start may owe the foreground while nobody is signed in. */
    internal val debt = ForegroundDebt(this) { PlayerNotification.startingNotification(this) }

    override fun onCreate() {
        super.onCreate()
        val entry = appEntry<PlaybackAppEntry>()
        if (!::profile.isInitialized) profile = entry.currentProfile
        if (!::openProfiles.isInitialized) openProfiles = entry.openProfiles
        if (!::profileStore.isInitialized) profileStore = entry.profileStore
        idlePlayer = IdlePlayer(Looper.getMainLooper())
        val first = profile.openEntryOrNull<PlayerProfileEntry>()?.let {
            buildProfilePlayback(it, { session?.held }, ::onProfileClosed)
        }
        val initialPlayer: Player = if (first != null && !first.left) {
            PlaybackServiceRunning.set(true)
            active = first
            activeProfileId.value = first.profileId
            first.chapters
        } else {
            checkNotNull(idlePlayer)
        }
        val commands = PlayerCommands(
            ownPackage = packageName,
            handle = { cmd -> active?.let { handleCommand(it, cmd) } },
            buttons = { active?.publisher?.buttons().orEmpty() },
            cars = androidAuto(),
            browser = CarProfileBrowser(
                items = CarItems(resources, CarCovers.authority(packageName), ""),
                profiles = carProfileSwitcher(profileStore, openProfiles, activeProfileId) { ended },
                active = { active?.browser },
                scope = serviceScope,
                closed = { ended },
                notices = NoticeAsLine(CarTexts(resources)),
                signedOutError = { carSignedOutError(sessionActivity(null)) },
            ),
            asks = { active?.asks },
            resume = { active?.resume() ?: Futures.immediateFailedFuture(UnsupportedOperationException("No profile")) },
            signedOutError = { carSignedOutError(sessionActivity(null)) },
        )
        val mediaSession = MediaLibrarySession.Builder(this, initialPlayer, commands)
            .setBitmapLoader(DelegatingBitmapLoader { active?.bitmapLoader })
            .apply { sessionActivity(null, active?.profileId.orEmpty())?.let(::setSessionActivity) }
            .build()
        session = SessionHold(this, mediaSession)
        setMediaNotificationProvider(PlayerNotification.provider(this))
        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                active?.onForegroundStartNotAllowed()
            }
        })
        watchProfiles()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startSeen = true
        debt.onStart(intent, noBook = ended || active?.book?.hasBook != true)
        if (hasActiveOrSwitchingProfile()) return super.onStartCommand(intent, flags, startId)
        debt.settle()
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        if (ended) return null
        hasActiveOrSwitchingProfile()
        return session?.held
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val current = active ?: return
        val stops = stopsWhenTaskRemoved(
            current.engine.playWhenReady,
            current.engine.playbackState,
            current.watcher.willResume,
        )
        if (stops) pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        debt.release()
        ended = true
        PlaybackServiceRunning.set(false)
        active?.destroy()
        active = null
        activeProfileId.value = null
        session?.release()
        idlePlayer = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun hasActiveOrSwitchingProfile(): Boolean {
        if (ended || session == null) return false
        val current = active
        if (current != null && !current.open.isOpen) {
            onProfileClosed(current)
            if (openProfiles.current.value == null && openProfiles.shown.value.state is SessionState.SignedOut) {
                onSignedOut()
            }
        }
        return active != null ||
            openProfiles.current.value != null ||
            openProfiles.shown.value.state !is SessionState.SignedOut
    }

    private fun onProfileClosed(closing: ProfilePlayback) {
        closing.leave {
            if (active === closing) {
                active = null
                activeProfileId.value = null
                idlePlayer?.let { session?.held?.setPlayer(it) }
                session?.held?.setSessionExtras(Bundle.EMPTY)
                session?.held?.setMediaButtonPreferences(emptyList())
            }
        }
    }

    private fun activate(open: OpenEntry<PlayerProfileEntry>) {
        if (ended || active?.open?.profileId == open.profileId && active?.open?.isOpen == true) return
        active?.let(::onProfileClosed)
        val next = buildProfilePlayback(open, { session?.held }, ::onProfileClosed)
        if (next.left) return
        PlaybackServiceRunning.set(true)
        active = next
        session?.held?.setPlayer(next.chapters)
        sessionActivity(null, next.profileId)?.let { session?.held?.setSessionActivity(it) }
        session?.held?.setMediaButtonPreferences(next.publisher.buttons())
        activeProfileId.value = next.profileId
        session?.held?.notifyAllCarPlaces()
    }

    private fun onSignedOut() {
        if (ended) return
        active?.let(::onProfileClosed)
        PlaybackServiceRunning.set(false)
        sessionActivity(null)?.let { session?.held?.setSessionActivity(it) }
        session?.held?.let { held ->
            held.notifyAllCarPlaces()
            held.sendError(carSignedOutError(sessionActivity(null)))
        }
        if (startSeen) {
            debt.settle()
            pauseAllPlayersAndStopSelf()
        }
    }

    private fun watchProfiles() {
        serviceScope.launch {
            combine(openProfiles.current, openProfiles.shown) { graph, shown -> graph to shown.state }
                .collect { (graph, state) ->
                    if (ended) return@collect
                    when {
                        graph != null -> {
                            val open = profile.openEntryOrNull<PlayerProfileEntry>()
                            if (open != null && open.profileId == graph.profileId) activate(open)
                        }
                        state is SessionState.SignedOut -> onSignedOut()
                        else -> active?.let(::onProfileClosed)
                    }
                }
        }
        serviceScope.launch {
            combine(profileStore.profiles, activeProfileId) { profiles, currentId ->
                carProfilesOf(profiles, currentId)
            }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    if (ended) return@collect
                    session?.held?.notifyChildrenChanged(CarIds.of(CarPlace.Root), Int.MAX_VALUE, null)
                    session?.held?.notifyChildrenChanged(CarIds.of(CarPlace.Tab.Profiles), Int.MAX_VALUE, null)
                }
        }
    }

    companion object {
        fun stopsWhenTaskRemoved(playWhenReady: Boolean, playbackState: Int, resumesByItself: Boolean): Boolean =
            !resumesByItself &&
                (!playWhenReady || playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED)
    }
}

private fun PlaybackService.buildProfilePlayback(
    open: OpenEntry<PlayerProfileEntry>,
    held: () -> MediaLibraryService.MediaLibrarySession?,
    onClosed: (ProfilePlayback) -> Unit,
): ProfilePlayback = ProfilePlayback(
    service = this,
    open = open,
    debt = debt,
    onExtras = { held()?.setSessionExtras(it) },
    onButtons = { held()?.setMediaButtonPreferences(it) },
    onSessionActivity = { loaded, id ->
        sessionActivity(loaded.readerBookId, id)?.let { held()?.setSessionActivity(it) }
    },
    onTabChanged = { held()?.notifyChildrenChanged(CarIds.of(it), Int.MAX_VALUE, null) },
    onProfileClosed = onClosed,
)

private fun MediaLibraryService.MediaLibrarySession.notifyAllCarPlaces() {
    notifyChildrenChanged(CarIds.of(CarPlace.Root), Int.MAX_VALUE, null)
    CarPlace.Tab.entries.forEach { tab -> notifyChildrenChanged(CarIds.of(tab), Int.MAX_VALUE, null) }
}

private fun carProfileSwitcher(
    profileStore: ProfileStore,
    openProfiles: OpenProfiles,
    activeProfileId: MutableStateFlow<String?>,
    ended: () -> Boolean,
): CarProfileSwitcher = object : CarProfileSwitcher {
    override fun profiles(): List<CarNode.Profile> =
        carProfilesOf(profileStore.profiles.value, activeProfileId.value ?: openProfiles.current.value?.profileId)

    override fun activeProfileId(): String? = activeProfileId.value

    override suspend fun switchTo(profileId: String): Boolean = when {
        ended() -> false
        activeProfileId.value == profileId -> true
        profileStore.profile(profileId)?.kind?.isAudioCapable() != true -> false
        else -> {
            profileStore.switchTo(profileId)
            withTimeoutOrNull(SwitchTimeoutMillis) {
                activeProfileId.first { it == profileId || ended() }
            } == profileId
        }
    }
}

private fun PlaybackService.handleCommand(current: ProfilePlayback, command: PlayerCommand) {
    if (command != PlayerCommand.CloseBook) {
        current.handle(command)
        return
    }
    debt.settle()
    current.handle(PlayerCommand.CloseBook)
    pauseAllPlayersAndStopSelf()
}

/**
 * Waits for what was launched in this scope so far: the last writes of a book that was just closed, which
 * whoever closes the profile lets end before the profile's stores go.
 */
internal suspend fun CoroutineScope.joinLaunched() = coroutineContext.job.children.toList().joinAll()

/** The one car there is: Android Auto as Google signed it, asked of the system at each request. */
private fun Context.androidAuto() = CarControllers.androidAuto(packageManager)
