package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.narration.DefaultNarrationCursor
import app.tfdn.lirelle.core.audio.narration.NarrationPositionWriter
import app.tfdn.lirelle.core.audio.narration.ReadAlongMap
import app.tfdn.lirelle.core.audio.narration.ReadAlongMapStore
import app.tfdn.lirelle.core.audio.playback.AudioSessionCallbacks
import app.tfdn.lirelle.core.audio.playback.IosPlaybackSnapshot
import app.tfdn.lirelle.core.audio.playback.NowPlayingMetadata
import app.tfdn.lirelle.core.audio.playback.RemoteCommandHandlers
import app.tfdn.lirelle.core.audio.position.ListeningConflicts
import app.tfdn.lirelle.core.audio.position.LocalPlayback
import app.tfdn.lirelle.core.audio.position.PlaybackFlusher
import app.tfdn.lirelle.core.audio.position.PlaybackOutbox
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.position.PositionWriter
import app.tfdn.lirelle.core.audio.position.WrittenPlace
import app.tfdn.lirelle.core.audio.settings.PlayerSettings
import app.tfdn.lirelle.core.audio.settings.PlayerSettingsStore
import app.tfdn.lirelle.core.audio.timer.SleepChoice
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.offline.KeptBookData
import app.tfdn.lirelle.core.downloads.offline.KeptReading
import app.tfdn.lirelle.core.ids.AuthorId
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.MonotonicClock
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.model.AudioAsset
import app.tfdn.lirelle.core.library.model.AudioChapter
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.AuthorRef
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.MediaProfile
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.SeriesRef
import app.tfdn.lirelle.core.library.offline.BookHolds
import app.tfdn.lirelle.core.library.offline.DownloadedFiles
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.reader.sync.LocalNarration
import app.tfdn.lirelle.core.reader.sync.NarrationStore
import app.tfdn.lirelle.core.reader.sync.OutboxFlusher
import app.tfdn.lirelle.core.testing.FakeAudioRepository
import app.tfdn.lirelle.core.testing.FakeLibraryRepository
import app.tfdn.lirelle.core.testing.FakeReadAlongRepository
import app.tfdn.lirelle.core.testing.FakeReaderRepository
import app.tfdn.lirelle.core.testing.InMemoryOutbox
import app.tfdn.lirelle.feature.player.service.PlayerCommand
import io.ktor.http.URLBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okio.Path
import okio.Path.Companion.toPath

@OptIn(ExperimentalCoroutinesApi::class)
class IosPlayerConnectionTest {

    private val bookId = BookId("book-1")
    private val nextBookId = BookId("book-2")
    private val seriesId = SeriesId("series-1")

    private val twoAssetManifest = AudioManifest(
        bookId = bookId,
        contentVersion = "v1",
        title = "Dune",
        authors = listOf("Frank Herbert"),
        narrators = listOf("Scott Brick"),
        hasCover = true,
        assets = listOf(
            AudioAsset(
                assetId = "asset-1",
                fileId = FileId("f1"),
                sequence = 1,
                format = "m4b",
                durationMs = 60_000L,
                sizeBytes = 100L,
                etag = "e1",
            ),
            AudioAsset(
                assetId = "asset-2",
                fileId = FileId("f2"),
                sequence = 2,
                format = "m4b",
                durationMs = 40_000L,
                sizeBytes = 100L,
                etag = "e2",
            ),
        ),
        chapters = listOf(
            AudioChapter(
                id = "ch-1",
                title = "Chapter 1",
                assetId = "asset-1",
                sequence = 1,
                startMs = 0L,
                endMs = 60_000L,
                assetOffsetMs = 0L,
            ),
            AudioChapter(
                id = "ch-2",
                title = "Chapter 2",
                assetId = "asset-2",
                sequence = 2,
                startMs = 60_000L,
                endMs = 100_000L,
                assetOffsetMs = 0L,
            ),
        ),
        totalDurationMs = 100_000L,
    )

    @Test
    fun streamRequestPrefersLocalDownloadAndProtectsCrossOriginCredentials() = runTest {
        val localPath = "/tmp/lirelle/audio/asset-1.m4b".toPath()
        val downloaded = object : DownloadedFiles {
            override suspend fun text(bookId: BookId, fileId: FileId): Path? = null
            override fun audio(url: String): Path? = if (url.endsWith("/asset-1")) localPath else null
        }
        val authorizer = object : IosSessionAuthorizer {
            override val serverUrl: String = "https://books.example"
            override suspend fun authHeader(): Pair<String, String> = "Authorization" to "Bearer secret"
            override fun rewriteSameOriginUrl(url: URLBuilder) {
                url.parameters.append("apiKey", "k-123")
            }
        }
        val agent = UserAgent("Lirelle/1.0", "Lirelle/1.0 (iOS 18; iPhone)")

        val localReq = resolveStreamRequest("https://books.example/audio/asset-1", downloaded, agent, authorizer)
        assertTrue(localReq.isLocal)
        assertEquals(localPath.toString(), localReq.url)
        assertTrue(localReq.headers.isEmpty())

        val sameOriginReq = resolveStreamRequest("https://books.example/audio/asset-2", downloaded, agent, authorizer)
        assertFalse(sameOriginReq.isLocal)
        assertEquals("https://books.example/audio/asset-2?apiKey=k-123", sameOriginReq.url)
        assertEquals("Bearer secret", sameOriginReq.headers["Authorization"])
        assertEquals(agent.value, sameOriginReq.headers["User-Agent"])

        val crossOriginReq = resolveStreamRequest("https://cdn.other.org/audio/asset-2", downloaded, agent, authorizer)
        assertFalse(crossOriginReq.isLocal)
        assertEquals("https://cdn.other.org/audio/asset-2", crossOriginReq.url)
        assertNull(crossOriginReq.headers["Authorization"])
        assertEquals(agent.value, crossOriginReq.headers["User-Agent"])
    }

    @Test
    fun loadsBookAdvancesAcrossAssetsAndPublishesFinishedNextVolume() = runTest {
        val harness = createHarness()
        val connection = harness.connection

        connection.send(PlayerCommand.LoadBook(bookId, fromStart = true, play = true))
        advanceUntilIdle()

        assertTrue(harness.serviceRunningLog.last())
        assertEquals(listOf(bookId), harness.holds.held)
        assertEquals(1, harness.engine.loadedRequests.size)
        assertEquals(bookId, connection.snapshot.value.bookId)
        assertEquals(0, connection.snapshot.value.chapterIndex)
        assertTrue(connection.snapshot.value.playWhenReady)

        // End of first asset seamlessly advances to second asset
        harness.engine.triggerEnd()
        advanceUntilIdle()
        assertEquals(2, harness.engine.loadedRequests.size)
        assertTrue(harness.engine.loadedRequests[1].url.contains("asset-2"))

        // End of last asset marks book finished and resolves next volume
        harness.engine.triggerEnd()
        advanceUntilIdle()
        assertTrue(connection.snapshot.value.ended)
        assertFalse(connection.snapshot.value.playWhenReady)
        assertEquals(nextBookId, connection.snapshot.value.extras.finished?.nextVolume?.bookId)

        // CloseBook stops playback and releases hold
        connection.send(PlayerCommand.CloseBook)
        advanceUntilIdle()
        assertNull(connection.snapshot.value.bookId)
        assertTrue(harness.holds.held.isEmpty())
        assertFalse(harness.serviceRunningLog.last())
    }

    @Test
    fun seekAcrossAssetsSpeedAndSleepTimerWork() = runTest {
        val harness = createHarness()
        val connection = harness.connection

        connection.send(PlayerCommand.LoadBook(bookId, fromStart = true, play = true))
        advanceUntilIdle()

        // Seek into chapter 2 (second asset)
        connection.send(PlayerCommand.SeekBookTime(75_000L))
        advanceUntilIdle()
        assertEquals(1, connection.snapshot.value.chapterIndex)
        assertEquals(15_000L, connection.snapshot.value.positionMs)
        assertEquals(2, harness.engine.loadedRequests.size)

        // Speed changes persist and update snapshot
        connection.send(PlayerCommand.SetSpeed(1.5f))
        advanceUntilIdle()
        assertEquals(1.5f, connection.snapshot.value.speed)
        assertEquals(1.5f, harness.settings.speedOf(bookId))

        // Sleep timer starts and cancels cleanly
        connection.send(PlayerCommand.StartSleep(SleepChoice.Minutes(15)))
        advanceUntilIdle()
        assertEquals(SleepChoice.Minutes(15), connection.snapshot.value.extras.sleep?.choice)

        connection.send(PlayerCommand.CancelSleep)
        advanceUntilIdle()
        assertNull(connection.snapshot.value.extras.sleep)

        connection.release()
        assertTrue(harness.engine.closed)
        assertTrue(harness.holds.held.isEmpty())
    }

    @Test
    fun fallsBackToKeptManifestWhenOffline() = runTest {
        val harness = createHarness(offline = true)
        val connection = harness.connection

        connection.send(PlayerCommand.LoadBook(bookId, fromStart = true, play = false))
        advanceUntilIdle()

        assertEquals(bookId, connection.snapshot.value.bookId)
        assertFalse(connection.snapshot.value.extras.loadFailed)
        assertFalse(connection.snapshot.value.playWhenReady)
        assertNotNull(harness.engine.lastNowPlaying)
        assertEquals("Dune", harness.engine.lastNowPlaying?.title)
    }

    @Test
    fun appliesRewindOnResumeAfterPause() = runTest {
        val harness = createHarness()
        val connection = harness.connection

        connection.send(PlayerCommand.LoadBook(bookId, fromStart = true, play = true))
        advanceUntilIdle()
        harness.engine.seekTo(20_000L)
        advanceUntilIdle()

        connection.playPause()
        advanceUntilIdle()
        connection.playPause()
        advanceUntilIdle()

        assertEquals(18_000L, connection.snapshot.value.positionMs)
        assertTrue(connection.snapshot.value.playWhenReady)
    }

    @Test
    fun clearsPlaybackIntentOnEngineFailureSoSinglePlayPauseRetries() = runTest {
        val harness = createHarness()
        val connection = harness.connection

        connection.send(PlayerCommand.LoadBook(bookId, fromStart = true, play = true))
        advanceUntilIdle()
        val loadsBefore = harness.engine.loadedRequests.size

        harness.engine.fail()
        advanceUntilIdle()
        assertTrue(connection.snapshot.value.error)
        assertFalse(connection.snapshot.value.playWhenReady)

        connection.playPause()
        advanceUntilIdle()
        assertEquals(loadsBefore + 1, harness.engine.loadedRequests.size)
        assertTrue(connection.snapshot.value.playWhenReady)
    }

    private fun TestScope.createHarness(offline: Boolean = false): TestHarness {
        val engine = FakeIosPlaybackEngine()
        val holds = RecordingBookHolds()
        val playbackStore = MemoryPlaybackStore()
        val playbackOutbox = MemoryPlaybackOutbox()
        val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000L))
        val monotonic = FixedMonotonicClock()
        val audioRepo = fakeAudioRepo(offline)
        val libraryRepo = FakeLibraryRepository().apply {
            bookResult = if (offline) {
                ApiResult.Failure(ApiError.ServerUnreachable)
            } else {
                ApiResult.Success(sampleBookDetail())
            }
        }
        val kept = FakeKeptBookData(twoAssetManifest)
        val settings = MemoryPlayerSettingsStore()
        val flusher = PlaybackFlusher(playbackOutbox, playbackStore, audioRepo, backgroundScope, ReadingChanges())
        val conflicts = ListeningConflicts(playbackStore, playbackOutbox, clock) { flusher.kick() }
        val writer = PositionWriter(playbackStore, playbackOutbox, flusher, monotonic)
        val serviceRunningLog = mutableListOf<Boolean>()
        val authorizer = object : IosSessionAuthorizer {
            override val serverUrl: String = "https://books.example"
            override suspend fun authHeader(): Pair<String, String> = "Authorization" to "Bearer token"
        }
        val readerRepo = FakeReaderRepository()
        val narrationStores = createEmptyNarrationStores(readerRepo, clock, monotonic)
        val connection = IosPlayerConnection(
            sources = IosPlayerSources(
                library = libraryRepo,
                audio = audioRepo,
                readAlong = FakeReadAlongRepository(),
                reader = readerRepo,
                kept = kept,
                downloaded = DownloadedFiles.None,
                holds = holds,
                userAgent = UserAgent("LirelleTest/1.0", "LirelleTest/1.0 (iOS 18; iPhone)"),
                authorizer = authorizer,
            ),
            stores = IosPlayerStores(
                playbackStore = playbackStore,
                playbackOutbox = playbackOutbox,
                conflicts = conflicts,
                positionWriter = writer,
                narration = narrationStores,
                settings = settings,
                clock = clock,
                monotonicClock = monotonic,
            ),
            engine = engine,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob()),
            reportServiceRunning = serviceRunningLog::add,
        )
        return TestHarness(connection, engine, holds, settings, serviceRunningLog)
    }

    private fun TestScope.createEmptyNarrationStores(
        readerRepo: FakeReaderRepository,
        clock: Clock,
        monotonic: MonotonicClock,
    ): IosNarrationStores {
        val narrationStore = MemoryNarrationStore()
        val outbox = InMemoryOutbox()
        val flusher = OutboxFlusher(outbox, readerRepo, backgroundScope, clock, ReadingChanges())
        return IosNarrationStores(
            maps = object : ReadAlongMapStore {
                override suspend fun map(bookId: BookId, fileId: FileId, version: String?): ReadAlongMap? = null
            },
            narrations = narrationStore,
            positionWriter = NarrationPositionWriter(narrationStore, outbox, flusher, monotonic),
            cursor = DefaultNarrationCursor(),
        )
    }

    private fun fakeAudioRepo(offline: Boolean) = FakeAudioRepository().apply {
        manifestResult = if (offline) {
            ApiResult.Failure(ApiError.ServerUnreachable)
        } else {
            ApiResult.Success(twoAssetManifest)
        }
        playbackStateResult = if (offline) {
            ApiResult.Failure(ApiError.ServerUnreachable)
        } else {
            ApiResult.Success(null)
        }
        nextVolumeResult = ApiResult.Success(NextVolume(nextBookId, "Dune Messiah", seriesIndex = "2"))
    }

    private fun sampleBookDetail() = BookDetail(
        id = bookId,
        title = "Dune",
        subtitle = null,
        authors = listOf(AuthorRef(AuthorId("a1"), "Frank Herbert")),
        series = SeriesRef(seriesId, "Dune Chronicles", index = "1"),
        coverUrl = "https://books.example/cover.jpg",
        coverShape = CoverShape.Square,
        media = MediaProfile.AudioOnly,
        description = null,
        genres = emptyList(),
        rating = null,
        pageCount = null,
        publishedYear = null,
        publisher = null,
        language = null,
        isbn = null,
        libraryName = "Audiobooks",
        addedAt = null,
        narrators = listOf("Scott Brick"),
        collections = emptyList(),
        files = emptyList(),
        readState = null,
        startedAt = null,
    )
}

private class TestHarness(
    val connection: IosPlayerConnection,
    val engine: FakeIosPlaybackEngine,
    val holds: RecordingBookHolds,
    val settings: MemoryPlayerSettingsStore,
    val serviceRunningLog: List<Boolean>,
)

private class FakeIosPlaybackEngine : IosPlaybackEngine {
    private val mutableState = MutableStateFlow(IosPlaybackSnapshot())
    override val state: StateFlow<IosPlaybackSnapshot> = mutableState.asStateFlow()
    val loadedRequests = mutableListOf<IosStreamRequest>()
    var lastNowPlaying: NowPlayingMetadata? = null
    var closed: Boolean = false
    private var endCallback: (() -> Unit)? = null

    override fun load(
        request: IosStreamRequest,
        startPositionMs: Long,
        autoPlay: Boolean,
        onItemEnded: () -> Unit,
    ): Boolean {
        loadedRequests += request
        endCallback = onItemEnded
        mutableState.value = IosPlaybackSnapshot(
            isPlaying = autoPlay,
            positionMs = startPositionMs,
            rate = mutableState.value.rate,
            isLoaded = true,
        )
        return true
    }

    override fun play() = mutableState.update { it.copy(isPlaying = true) }

    override fun pause() = mutableState.update { it.copy(isPlaying = false) }

    override fun seekTo(positionMs: Long) = mutableState.update { it.copy(positionMs = positionMs) }

    fun fail() = mutableState.update { it.copy(isPlaying = false, isBuffering = false, hasFailed = true) }

    override fun setRate(rate: Float) = mutableState.update { it.copy(rate = rate) }

    override fun setVolume(volume: Float) = Unit

    override fun activate(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers) = Unit

    override fun updateNowPlaying(metadata: NowPlayingMetadata) {
        lastNowPlaying = metadata
    }

    override fun stop() {
        endCallback = null
        mutableState.value = IosPlaybackSnapshot()
    }

    override fun close() {
        closed = true
        stop()
    }

    fun triggerEnd() {
        endCallback?.invoke()
    }
}

private class RecordingBookHolds : BookHolds {
    val held = mutableListOf<BookId>()
    override fun hold(bookId: BookId) {
        held += bookId
    }

    override fun release(bookId: BookId) {
        held.remove(bookId)
    }
}

private class FixedClock(var current: Instant) : Clock {
    override fun now(): Instant = current
}

private class FixedMonotonicClock(var current: Long = 0L) : MonotonicClock {
    override fun nowMillis(): Long = current
}

private class MemoryPlaybackStore : PlaybackStore {
    private val positions = mutableMapOf<BookId, LocalPlayback>()
    private val versions = mutableMapOf<BookId, String>()
    private val written = mutableMapOf<BookId, Instant>()
    private val places = mutableMapOf<BookId, List<WrittenPlace>>()

    override suspend fun get(bookId: BookId): LocalPlayback? = positions[bookId]
    override suspend fun put(position: LocalPlayback) {
        positions[position.bookId] = position
    }

    override suspend fun knownVersion(bookId: BookId): String? = versions[bookId]
    override suspend fun setKnownVersion(bookId: BookId, version: String) {
        versions[bookId] = version
    }

    override suspend fun lastWritten(bookId: BookId): Instant? = written[bookId]
    override suspend fun setLastWritten(bookId: BookId, at: Instant, place: WrittenPlace?) {
        written[bookId] = at
        if (place != null) places[bookId] = places[bookId].orEmpty() + place
    }

    override suspend fun writtenPlaces(bookId: BookId): List<WrittenPlace> = places[bookId].orEmpty()
}

private class MemoryPlaybackOutbox : PlaybackOutbox {
    private val items = mutableListOf<LocalPlayback>()
    override suspend fun enqueue(p: LocalPlayback) {
        items.removeAll { it.bookId == p.bookId }
        items += p
    }

    override suspend fun pending(): List<LocalPlayback> = items.toList()
    override suspend fun markSent(p: LocalPlayback) {
        items.remove(p)
    }

    override suspend fun replace(old: LocalPlayback, new: LocalPlayback) {
        val index = items.indexOf(old)
        if (index >= 0) items[index] = new
    }
}

private class MemoryPlayerSettingsStore : PlayerSettingsStore {
    private val state = MutableStateFlow(PlayerSettings())
    private val speeds = mutableMapOf<BookId, Float>()
    private val narrationSpeeds = mutableMapOf<BookId, Float>()

    override val settings: Flow<PlayerSettings> = state
    override suspend fun update(transform: (PlayerSettings) -> PlayerSettings) {
        state.value = transform(state.value)
    }

    override suspend fun speedOf(bookId: BookId): Float? = speeds[bookId]
    override suspend fun setSpeed(bookId: BookId, speed: Float) {
        speeds[bookId] = speed
        state.value = state.value.copy(lastSpeed = speed)
    }

    override suspend fun narrationSpeedOf(bookId: BookId): Float? = narrationSpeeds[bookId]
    override suspend fun setNarrationSpeed(bookId: BookId, speed: Float) {
        narrationSpeeds[bookId] = speed
    }
}

private class FakeKeptBookData(private val manifest: AudioManifest) : KeptBookData {
    override suspend fun keep(
        detail: BookDetail,
        readingPercent: Int?,
        readAt: Instant?,
        replaceReading: Boolean,
    ) = Unit
    override suspend fun detail(bookId: BookId): BookDetail? = null
    override suspend fun reading(bookId: BookId): KeptReading? = null
    override fun coverFile(bookId: BookId): Path? = null
    override suspend fun keepManifest(manifest: AudioManifest) = Unit
    override suspend fun manifest(bookId: BookId): AudioManifest? = manifest.takeIf { it.bookId == bookId }
    override suspend fun keepMap(bookId: BookId, fileId: FileId, version: String?): Boolean = false
    override suspend fun map(bookId: BookId, fileId: FileId): ReadAlongMap? = null
    override suspend fun remove(bookId: BookId, format: DownloadFormat?) = Unit
}

private class MemoryNarrationStore : NarrationStore {
    private val places = mutableMapOf<FileId, LocalNarration>()
    override suspend fun get(fileId: FileId): LocalNarration? = places[fileId]
    override suspend fun put(n: LocalNarration) {
        places[n.fileId] = n
    }
}
