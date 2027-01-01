package app.tfdn.lirelle.feature.player.controller

import app.tfdn.lirelle.core.audio.narration.DefaultNarrationCursor
import app.tfdn.lirelle.core.audio.narration.NarrationPositionWriter
import app.tfdn.lirelle.core.audio.narration.ReadAlongMap
import app.tfdn.lirelle.core.audio.narration.ReadAlongMapStore
import app.tfdn.lirelle.core.audio.narration.SkippedNotice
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
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.offline.KeptBookData
import app.tfdn.lirelle.core.downloads.offline.KeptReading
import app.tfdn.lirelle.core.ids.AuthorId
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.MonotonicClock
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.model.AudioAsset
import app.tfdn.lirelle.core.library.model.AudioChapter
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.AuthorRef
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.MediaProfile
import app.tfdn.lirelle.core.library.model.OverlayItem
import app.tfdn.lirelle.core.library.model.OverlayResource
import app.tfdn.lirelle.core.library.model.OverlaySection
import app.tfdn.lirelle.core.library.model.ReadAlongPlaylist
import app.tfdn.lirelle.core.library.model.SpineEntry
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Path

@OptIn(ExperimentalCoroutinesApi::class)
class IosNarrationTest {

    private val bookId = BookId("ra-book-1")
    private val fileId = FileId("ra-file-1")
    private val audioBookId = BookId("audio-book-2")

    @Test
    fun loadNarrationOnlinePublishesHeardSentenceAndSections() = runTest {
        val harness = createNarrationHarness(offline = false)
        harness.connection.send(PlayerCommand.LoadNarration(bookId, fileId, play = false))
        runCurrent()

        val snap = harness.connection.snapshot.value
        assertEquals(fileId, snap.extras.narrationFileId)
        assertEquals(2, snap.chapters.size)
        assertEquals(0, snap.chapters[0].sectionIndex)
        assertEquals(2, snap.chapters[1].sectionIndex)

        val heard = harness.cursor.sentence.value
        assertNotNull(heard)
        assertEquals(bookId, heard.bookId)
        assertEquals(fileId, heard.fileId)
        assertEquals(0, heard.sectionIndex)
        assertEquals("s1", heard.fragment)
        assertFalse(heard.playing)

        harness.connection.release()
    }

    @Test
    fun loadNarrationOfflineFallsBackToKeptMapAndDetail() = runTest {
        val harness = createNarrationHarness(offline = true)
        harness.connection.send(PlayerCommand.LoadNarration(bookId, fileId, play = false))
        runCurrent()

        val snap = harness.connection.snapshot.value
        assertEquals(fileId, snap.extras.narrationFileId)
        assertFalse(snap.extras.loadFailed)
        assertEquals("s1", harness.cursor.sentence.value?.fragment)

        harness.connection.release()
    }

    @Test
    fun sentenceAndSectionJumpsAndSkippedNotice() = runTest {
        val harness = createNarrationHarness(offline = false)
        val notices = mutableListOf<SkippedNotice>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            harness.cursor.skipped.collect(notices::add)
        }

        harness.connection.send(PlayerCommand.LoadNarration(bookId, fileId, play = true))
        runCurrent()
        assertEquals("s1", harness.cursor.sentence.value?.fragment)
        assertTrue(harness.cursor.sentence.value?.playing == true)

        // NextSentence advances to s2 (at 5000ms) in section 0.
        harness.connection.send(PlayerCommand.NextSentence)
        runCurrent()
        assertEquals("s2", harness.cursor.sentence.value?.fragment)
        assertTrue(notices.isEmpty())

        // Playing naturally across skipped section 1 (size 10 KiB >= 6 KiB) into section 2 emits SkippedNotice.
        harness.engine.advancePosition(11_000L)
        advanceTimeBy(150L)
        runCurrent()
        assertEquals(2, harness.cursor.sentence.value?.sectionIndex)
        assertEquals("s3", harness.cursor.sentence.value?.fragment)
        assertEquals(1, notices.size)
        assertEquals(1, notices.single().sectionIndex)

        // Section jump via NarrationJumps goes back to section 0 and enables "Go back".
        val jumps = NarrationJumps(harness.connection)
        jumps.onSession(harness.connection.snapshot.value)
        jumps.goToSection(0)
        runCurrent()
        assertTrue(jumps.shown.value)
        assertEquals("s1", harness.cursor.sentence.value?.fragment)

        jumps.goBackInNarration()
        runCurrent()
        assertFalse(jumps.shown.value)

        collectJob.cancel()
        harness.connection.release()
    }

    @Test
    fun switchingToAudiobookOrClosingClearsNarrationCursor() = runTest {
        val harness = createNarrationHarness(offline = false)
        harness.connection.send(PlayerCommand.LoadNarration(bookId, fileId, play = false))
        runCurrent()
        assertNotNull(harness.cursor.sentence.value)

        // Switching to an audiobook clears narration cursor and narrationFileId.
        harness.connection.send(PlayerCommand.LoadBook(audioBookId, fromStart = false, play = false))
        runCurrent()
        assertNull(harness.cursor.sentence.value)
        assertNull(harness.connection.snapshot.value.extras.narrationFileId)

        // Load narration again, reach end, then CloseBook clears cursor.
        harness.connection.send(PlayerCommand.LoadNarration(bookId, fileId, play = false))
        runCurrent()
        harness.engine.triggerEnd()
        runCurrent()
        assertTrue(harness.connection.snapshot.value.extras.narrationFinished)
        assertEquals(bookId, harness.cursor.finished.value)

        harness.connection.send(PlayerCommand.CloseBook)
        advanceUntilIdle()
        assertNull(harness.cursor.sentence.value)
        assertNull(harness.cursor.finished.value)

        harness.connection.release()
    }

    private fun TestScope.createNarrationHarness(offline: Boolean): NarrationHarness {
        val map = sampleReadAlongMap()
        val detail = sampleReadAlongDetail()
        val engine = NarrationFakeEngine()
        val cursor = DefaultNarrationCursor()
        val clock = NarrationFixedClock(Instant.fromEpochMilliseconds(2_000_000L))
        val monotonic = NarrationFixedMonotonicClock()
        val audioRepo = FakeAudioRepository().apply {
            manifestResult = ApiResult.Success(sampleAudiobookManifest())
            playbackStateResult = ApiResult.Success(null)
        }
        val libraryRepo = FakeLibraryRepository().apply {
            bookResult = if (offline) ApiResult.Failure(ApiError.ServerUnreachable) else ApiResult.Success(detail)
        }
        val readerRepo = FakeReaderRepository()
        val kept = narrationKeptData(offline, detail, map)
        val stores = createNarrationPlayerStores(offline, map, audioRepo, readerRepo, cursor, clock, monotonic)
        val authorizer = object : IosSessionAuthorizer {
            override val serverUrl: String = "https://books.example"
            override suspend fun authHeader(): Pair<String, String> = "Authorization" to "Bearer token"
        }
        val connection = IosPlayerConnection(
            sources = IosPlayerSources(
                library = libraryRepo,
                audio = audioRepo,
                readAlong = FakeReadAlongRepository(),
                reader = readerRepo,
                kept = kept,
                downloaded = DownloadedFiles.None,
                holds = object : BookHolds {
                    override fun hold(bookId: BookId) = Unit
                    override fun release(bookId: BookId) = Unit
                },
                userAgent = UserAgent("LirelleTest/1.0", "LirelleTest/1.0 (iOS 18; iPhone)"),
                authorizer = authorizer,
            ),
            stores = stores,
            engine = engine,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob()),
            reportServiceRunning = {},
        )
        return NarrationHarness(connection, engine, cursor)
    }

    @Suppress("LongParameterList")
    private fun TestScope.createNarrationPlayerStores(
        offline: Boolean,
        map: ReadAlongMap,
        audioRepo: FakeAudioRepository,
        readerRepo: FakeReaderRepository,
        cursor: DefaultNarrationCursor,
        clock: Clock,
        monotonic: MonotonicClock,
    ): IosPlayerStores {
        val playbackStore = NarrationMemoryPlaybackStore()
        val playbackOutbox = NarrationMemoryPlaybackOutbox()
        val audioFlusher = PlaybackFlusher(playbackOutbox, playbackStore, audioRepo, backgroundScope, ReadingChanges())
        val conflicts = ListeningConflicts(playbackStore, playbackOutbox, clock) { audioFlusher.kick() }
        val narrationStore = object : NarrationStore {
            private val stored = mutableMapOf<FileId, LocalNarration>()
            override suspend fun get(fileId: FileId): LocalNarration? = stored[fileId]
            override suspend fun put(n: LocalNarration) {
                stored[n.fileId] = n
            }
        }
        val readingOutbox = InMemoryOutbox()
        val readingFlusher = OutboxFlusher(readingOutbox, readerRepo, backgroundScope, clock, ReadingChanges())
        val narrationStores = IosNarrationStores(
            maps = object : ReadAlongMapStore {
                override suspend fun map(bookId: BookId, fileId: FileId, version: String?): ReadAlongMap? =
                    map.takeIf { !offline && it.bookId == bookId && it.fileId == fileId }
            },
            narrations = narrationStore,
            positionWriter = NarrationPositionWriter(narrationStore, readingOutbox, readingFlusher, monotonic),
            cursor = cursor,
        )
        return IosPlayerStores(
            playbackStore = playbackStore,
            playbackOutbox = playbackOutbox,
            conflicts = conflicts,
            positionWriter = PositionWriter(playbackStore, playbackOutbox, audioFlusher, monotonic),
            narration = narrationStores,
            settings = NarrationMemorySettingsStore(),
            clock = clock,
            monotonicClock = monotonic,
        )
    }

    private fun narrationKeptData(offline: Boolean, detail: BookDetail, map: ReadAlongMap): KeptBookData =
        object : KeptBookData {
            override suspend fun keep(
                detail: BookDetail,
                readingPercent: Int?,
                readAt: Instant?,
                replaceReading: Boolean,
            ) = Unit
            override suspend fun detail(bookId: BookId): BookDetail? = detail.takeIf { offline && it.id == bookId }
            override suspend fun reading(bookId: BookId): KeptReading? = null
            override fun coverFile(bookId: BookId): Path? = null
            override suspend fun keepManifest(manifest: AudioManifest) = Unit
            override suspend fun manifest(bookId: BookId): AudioManifest? = null
            override suspend fun keepMap(bookId: BookId, fileId: FileId, version: String?): Boolean = false
            override suspend fun map(bookId: BookId, fileId: FileId): ReadAlongMap? =
                map.takeIf { offline && it.bookId == bookId && it.fileId == fileId }
            override suspend fun remove(bookId: BookId, format: DownloadFormat?) = Unit
        }

    private fun sampleReadAlongMap(): ReadAlongMap {
        val playlist = ReadAlongPlaylist(
            bookId = bookId,
            fileId = fileId,
            durationMs = 20_000L,
            items = listOf(
                OverlayItem(0, "text/ch1.xhtml", "s1", "audio/ch.m4a", 0L, 5_000L),
                OverlayItem(0, "text/ch1.xhtml", "s2", "audio/ch.m4a", 5_000L, 10_000L),
                OverlayItem(2, "text/ch2.xhtml", "s3", "audio/ch.m4a", 10_000L, 20_000L),
            ),
            sections = listOf(
                OverlaySection(index = 0, href = "text/ch1.xhtml", label = "Opening"),
                OverlaySection(index = 2, href = "text/ch2.xhtml", label = "Chapter Two"),
            ),
            resources = listOf(OverlayResource("audio/ch.m4a", "audio/mp4", sizeBytes = 50_000L)),
        )
        val spine = listOf(
            SpineEntry(index = 0, href = "text/ch1.xhtml", sizeBytes = 12_000L),
            SpineEntry(index = 1, href = "text/interlude.xhtml", sizeBytes = 10_000L),
            SpineEntry(index = 2, href = "text/ch2.xhtml", sizeBytes = 15_000L),
        )
        return ReadAlongMap(bookId, fileId, contentVersion = "v1", playlist = playlist, spine = spine)
    }

    private fun sampleReadAlongDetail() = BookDetail(
        id = bookId,
        title = "The Hobbit",
        subtitle = null,
        authors = listOf(AuthorRef(AuthorId("a1"), "J.R.R. Tolkien")),
        series = null,
        coverUrl = "https://books.example/hobbit.jpg",
        coverShape = CoverShape.Portrait,
        media = MediaProfile.TextAndAudio,
        description = null,
        genres = emptyList(),
        rating = null,
        pageCount = null,
        publishedYear = null,
        publisher = null,
        language = null,
        isbn = null,
        libraryName = "Books",
        addedAt = null,
        narrators = listOf("Andy Serkis"),
        collections = emptyList(),
        files = listOf(
            BookFile(
                id = fileId,
                kind = BookFileKind.ReadAlongEpub,
                format = "EPUB",
                sizeBytes = 50_000L,
                isPrimary = true,
                narrationSeconds = 20L,
                chapterCount = 2,
                contentVersion = "v1",
            ),
        ),
        readState = null,
        startedAt = null,
    )

    private fun sampleAudiobookManifest() = AudioManifest(
        bookId = audioBookId,
        contentVersion = "v1",
        title = "Dune",
        authors = listOf("Frank Herbert"),
        narrators = emptyList(),
        hasCover = false,
        assets = listOf(
            AudioAsset(
                assetId = "a1",
                fileId = FileId("af1"),
                sequence = 1,
                format = "m4b",
                durationMs = 30_000L,
                sizeBytes = 10L,
                etag = "e1",
            ),
        ),
        chapters = listOf(
            AudioChapter("c1", "Chapter 1", "a1", sequence = 1, startMs = 0L, endMs = 30_000L, assetOffsetMs = 0L),
        ),
        totalDurationMs = 30_000L,
    )
}

private class NarrationHarness(
    val connection: IosPlayerConnection,
    val engine: NarrationFakeEngine,
    val cursor: DefaultNarrationCursor,
)

private class NarrationFakeEngine : IosPlaybackEngine {
    private val mutableState = MutableStateFlow(IosPlaybackSnapshot())
    override val state: StateFlow<IosPlaybackSnapshot> = mutableState.asStateFlow()
    private var endCallback: (() -> Unit)? = null

    override fun load(
        request: IosStreamRequest,
        startPositionMs: Long,
        autoPlay: Boolean,
        onItemEnded: () -> Unit,
    ): Boolean {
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
    override fun currentPositionMs(): Long = mutableState.value.positionMs
    override fun setRate(rate: Float) = mutableState.update { it.copy(rate = rate) }
    override fun setVolume(volume: Float) = Unit
    override fun activate(callbacks: AudioSessionCallbacks, remoteHandlers: RemoteCommandHandlers) = Unit
    override fun updateNowPlaying(metadata: NowPlayingMetadata) = Unit
    override fun stop() {
        endCallback = null
        mutableState.value = IosPlaybackSnapshot()
    }

    override fun close() = stop()

    fun advancePosition(positionMs: Long) = mutableState.update { it.copy(positionMs = positionMs) }
    fun triggerEnd() = endCallback?.invoke() ?: Unit
}

private class NarrationFixedClock(var current: Instant) : Clock {
    override fun now(): Instant = current
}

private class NarrationFixedMonotonicClock(var current: Long = 0L) : MonotonicClock {
    override fun nowMillis(): Long = current
}

private class NarrationMemoryPlaybackStore : PlaybackStore {
    private val positions = mutableMapOf<BookId, LocalPlayback>()
    override suspend fun get(bookId: BookId): LocalPlayback? = positions[bookId]
    override suspend fun put(position: LocalPlayback) {
        positions[position.bookId] = position
    }

    override suspend fun knownVersion(bookId: BookId): String? = null
    override suspend fun setKnownVersion(bookId: BookId, version: String) = Unit
    override suspend fun lastWritten(bookId: BookId): Instant? = null
    override suspend fun setLastWritten(bookId: BookId, at: Instant, place: WrittenPlace?) = Unit
    override suspend fun writtenPlaces(bookId: BookId): List<WrittenPlace> = emptyList()
}

private class NarrationMemoryPlaybackOutbox : PlaybackOutbox {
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

private class NarrationMemorySettingsStore : PlayerSettingsStore {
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
    }

    override suspend fun narrationSpeedOf(bookId: BookId): Float? = narrationSpeeds[bookId]
    override suspend fun setNarrationSpeed(bookId: BookId, speed: Float) {
        narrationSpeeds[bookId] = speed
    }
}
