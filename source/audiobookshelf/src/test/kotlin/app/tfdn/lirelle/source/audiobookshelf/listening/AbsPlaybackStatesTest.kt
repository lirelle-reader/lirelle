package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.PlaybackWrite
import app.tfdn.lirelle.core.library.model.PlaybackWriteResult
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.library.AbsBookPages
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ListeningRig
import app.tfdn.lirelle.source.audiobookshelf.testing.PetitPrinceId
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.answerRecordedAccount
import app.tfdn.lirelle.source.audiobookshelf.testing.expandedItem
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemPath
import app.tfdn.lirelle.source.audiobookshelf.testing.progressPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedManifest
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.routeAnswer
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/** When the position written was taken. */
private val Captured: Instant = Instant.parse("2026-11-28T09:30:00.123Z")

/** The version of the recorded record of H2G2: its `lastUpdate`, as text. */
private const val H2g2Version = "1795697669090"

/** How long a slow server takes to answer an item. */
private const val SlowItemMillis = 500L

/**
 * The place shared with Audiobookshelf's apps: read from the account's record of the book (`GET api/me/progress/:id`,
 * 404 when there is none), and written (`PATCH`) only when the record still has the version the write is made over,
 * its `lastUpdate` as text. A record written since is overtaken, and a write over files that changed is told so.
 */
class AbsPlaybackStatesTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ListeningRig
    private val manifest = recordedManifest()
    private val track5 = manifest.timeline.tracks[4]

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        routes.answer(itemPath(H2g2Id), fixtureBody("item-h2g2-expanded"))
        routes.answer(itemPath(PetitPrinceId), fixtureBody("item-petit-prince-expanded"))
        rig = ListeningRig(server)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun record(name: String = "progress-h2g2", itemId: String = H2g2Id) =
        ProgressRecord(routes, itemId, recordedRecord(name))

    private fun write(
        baseVersion: String?,
        assetId: String = track5.ino,
        positionMs: Long = 1_000,
        contentVersion: String = manifest.audio.contentVersion,
    ) = PlaybackWrite(
        assetId = assetId,
        positionMs = positionMs,
        capturedAt = Captured,
        operationId = "op-1",
        baseVersion = baseVersion,
        contentVersion = contentVersion,
    )

    private fun save(write: PlaybackWrite, bookId: String = H2g2Id) =
        runBlocking { rig.audio.savePlaybackState(BookId(bookId), write) }

    private fun state(bookId: String = H2g2Id) = runBlocking { rig.audio.playbackState(BookId(bookId)) }

    private fun progressRequests() = routes.requests(progressPath(H2g2Id)).map { it.method }

    @Test
    fun `the state is the record's place on the book's files, its date its version`() {
        record()

        val state = (state() as ApiResult.Success).value!!

        val (track, offset) = manifest.timeline.placeOf(16_432_300)
        assertThat(state.assetId).isEqualTo(track.ino)
        assertThat(state.positionMs).isEqualTo(offset)
        // From the place and the book's length, not the stored progress (0.92).
        assertThat(state.percentage).isWithin(1e-6).of(16_432_300 * 100.0 / manifest.timeline.totalMs)
        assertThat(state.completed).isFalse()
        assertThat(state.version).isEqualTo(H2g2Version)
        assertThat(state.capturedAt).isEqualTo(Instant.fromEpochMilliseconds(1_795_697_669_090))
        assertThat(state.contentVersion).isNull()
    }

    /** The item of H2G2 answered as recorded, a while after it is asked: long enough for the others to ask it too. */
    private fun answerItemSlowly() {
        val body = fixtureBody("item-h2g2-expanded")
        routes.answer(itemPath(H2g2Id)) {
            Thread.sleep(SlowItemMillis)
            routeAnswer(body)
        }
    }

    @Test
    fun `the state asked while the item is read again is placed on the files just read, not on the kept ones`() {
        record()
        val (track, offset) = manifest.timeline.placeOf(16_432_300)
        // Kept from before: the file the record's place is in was not there yet.
        val item = expandedItem("item-h2g2-expanded")
        val before = item.media.tracks.filter { it.ino != track.ino }
        rig.manifests.remember(item.copy(media = item.media.copy(tracks = before)))
        answerItemSlowly()

        val state = runBlocking(Dispatchers.IO) {
            val manifestAsked = async { rig.audio.manifest(BookId(H2g2Id)) }
            val stateAsked = async { rig.audio.playbackState(BookId(H2g2Id)) }
            manifestAsked.await()
            (stateAsked.await() as ApiResult.Success).value!!
        }

        assertThat(state.assetId).isEqualTo(track.ino)
        assertThat(state.positionMs).isEqualTo(offset)
        assertThat(routes.requests(itemPath(H2g2Id))).hasSize(1)
    }

    @Test
    fun `the manifest, the page and the state of a book asked at once read its item once`() {
        record()
        answerRecordedAccount(routes)
        answerItemSlowly()
        val pages = AbsBookPages(rig.profileServer, rig.progress, rig.browse.whole, rig.manifests)

        val answers = runBlocking(Dispatchers.IO) {
            listOf(
                async { rig.audio.manifest(BookId(H2g2Id)) },
                async { pages.book(BookId(H2g2Id)) },
                async { rig.audio.playbackState(BookId(H2g2Id)) },
            ).awaitAll()
        }

        assertThat(answers.all { it is ApiResult.Success }).isTrue()
        assertThat(routes.requests(itemPath(H2g2Id))).hasSize(1)
    }

    @Test
    fun `a reading shared with a caller that is cancelled is made again for the others`() {
        answerItemSlowly()

        val answer = runBlocking(Dispatchers.IO) {
            val leading = async { rig.audio.manifest(BookId(H2g2Id)) }
            delay(SlowItemMillis / 5)
            val sharing = async { rig.audio.manifest(BookId(H2g2Id)) }
            delay(SlowItemMillis / 5)
            leading.cancel()
            sharing.await()
        }

        assertThat((answer as ApiResult.Success).value.contentVersion).isEqualTo(manifest.audio.contentVersion)
        assertThat(routes.requests(itemPath(H2g2Id))).hasSize(2)
    }

    @Test
    fun `a finished record is completed`() {
        record("progress-petit-prince", PetitPrinceId)

        val state = (state(PetitPrinceId) as ApiResult.Success).value!!

        assertThat(state.completed).isTrue()
    }

    @Test
    fun `no record is no state, a book the account may not see is not found`() {
        assertThat(state()).isEqualTo(ApiResult.Success(null))

        routes.fail(progressPath(H2g2Id), 403)
        assertThat((state() as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }

    @Test
    fun `a write over the record's version is read, then written with the audio fields alone`() {
        val progress = record()
        primeManifest()

        val answer = save(write(baseVersion = H2g2Version))

        // The server keeps the date sent over a record that stood: the new version is known without reading it again.
        assertThat(progressRequests()).containsExactly("GET", "PATCH").inOrder()
        val bookMs = track5.startMs + 1_000
        val totalMs = manifest.timeline.totalMs
        assertThat(progress.writes.single()).isEqualTo(
            JsonObject(
                mapOf(
                    "currentTime" to JsonPrimitive(bookMs / 1000.0),
                    "duration" to JsonPrimitive(totalMs / 1000.0),
                    "progress" to JsonPrimitive(bookMs.toDouble() / totalMs),
                    "lastUpdate" to JsonPrimitive(Captured.toEpochMilliseconds()),
                ),
            ),
        )
        val saved = ((answer as ApiResult.Success).value as PlaybackWriteResult.Saved).state
        assertThat(saved.version).isEqualTo(Captured.toEpochMilliseconds().toString())
        assertThat(saved.capturedAt).isEqualTo(Instant.fromEpochMilliseconds(Captured.toEpochMilliseconds()))
        assertThat(saved.assetId).isEqualTo(track5.ino)
        assertThat(saved.positionMs).isEqualTo(1_000)
        assertThat(saved.percentage).isWithin(1e-6).of(bookMs * 100.0 / totalMs)
        assertThat(saved.completed).isFalse()
    }

    @Test
    fun `another app writing just after this write cannot pass for it`() {
        val progress = record()
        progress.afterWrite = { it.with("lastUpdate", JsonPrimitive(Captured.toEpochMilliseconds() + 40)) }

        val answer = save(write(baseVersion = H2g2Version))

        val saved = ((answer as ApiResult.Success).value as PlaybackWriteResult.Saved).state
        assertThat(saved.version).isEqualTo(Captured.toEpochMilliseconds().toString())
    }

    @Test
    fun `a write within the book's last ten seconds is read again, for the finished mark the server may set`() {
        val progress = record()
        val last = manifest.timeline.tracks.last()
        val positionMs = manifest.timeline.totalMs - last.startMs - 5_000
        progress.afterWrite = { it.with("isFinished", JsonPrimitive(true)) }

        val answer = save(write(baseVersion = H2g2Version, assetId = last.ino, positionMs = positionMs))

        assertThat(progressRequests()).containsExactly("GET", "PATCH", "GET").inOrder()
        val saved = ((answer as ApiResult.Success).value as PlaybackWriteResult.Saved).state
        assertThat(saved.completed).isTrue()
        assertThat(saved.version).isEqualTo(Captured.toEpochMilliseconds().toString())
    }

    @Test
    fun `a record written since the version the write is made over overtakes it, and nothing is written`() {
        val progress = record()

        val answer = save(write(baseVersion = "1795697000000"))

        assertThat(answer).isEqualTo(ApiResult.Success(PlaybackWriteResult.Overtaken))
        assertThat(progress.writes).isEmpty()
    }

    @Test
    fun `a write made over no record creates it, dated by the server`() {
        val progress = ProgressRecord(routes, H2g2Id, record = null)

        val answer = save(write(baseVersion = null))

        assertThat(progress.writes).hasSize(1)
        assertThat(progressRequests()).containsExactly("GET", "PATCH", "GET").inOrder()
        val saved = ((answer as ApiResult.Success).value as PlaybackWriteResult.Saved).state
        assertThat(saved.version).isEqualTo(ProgressRecord.CreatedAt.toString())
    }

    @Test
    fun `a write made over no record that meets one, or over a record that finds none, is overtaken`() {
        val progress = record()
        assertThat(save(write(baseVersion = null))).isEqualTo(ApiResult.Success(PlaybackWriteResult.Overtaken))

        progress.record = null
        assertThat(save(write(baseVersion = H2g2Version))).isEqualTo(ApiResult.Success(PlaybackWriteResult.Overtaken))
        assertThat(progress.writes).isEmpty()
    }

    @Test
    fun `a write on a finished record sends no finished mark, which the server clears itself`() {
        val petitPrince = recordedManifest("item-petit-prince-expanded")
        val progress = record("progress-petit-prince", PetitPrinceId)
        val version = recordedRecord("progress-petit-prince")["lastUpdate"].toString()

        val answer = save(
            write(
                baseVersion = version,
                assetId = petitPrince.timeline.tracks.single().ino,
                positionMs = 30_000,
                contentVersion = petitPrince.audio.contentVersion,
            ),
            PetitPrinceId,
        )

        val sent = progress.writes.single()
        assertThat(sent.keys).containsExactly("currentTime", "duration", "progress", "lastUpdate")
        assertThat(sent.getValue("currentTime")).isEqualTo(JsonPrimitive(30.0))
        val saved = ((answer as ApiResult.Success).value as PlaybackWriteResult.Saved).state
        assertThat(saved.completed).isFalse()
    }

    @Test
    fun `files changed since the write was made are read again, and still changed nothing is written`() {
        val progress = record()
        primeManifest()

        val answer = save(write(baseVersion = H2g2Version, contentVersion = "0123456789abcdef"))

        assertThat(answer).isEqualTo(ApiResult.Success(PlaybackWriteResult.ContentChanged))
        assertThat(routes.requests(itemPath(H2g2Id))).hasSize(2)
        assertThat(progress.writes).isEmpty()
    }

    @Test
    fun `when the manifest kept is older than the write's the item read again is the write's, and it is written`() {
        val progress = record()
        val item = expandedItem("item-h2g2-expanded")
        rig.manifests.remember(item.copy(media = item.media.copy(tracks = item.media.tracks.dropLast(1))))

        val answer = save(write(baseVersion = H2g2Version))

        assertThat((answer as ApiResult.Success).value).isInstanceOf(PlaybackWriteResult.Saved::class.java)
        assertThat(routes.requests(itemPath(H2g2Id))).hasSize(1)
        assertThat(progress.writes).hasSize(1)
    }

    @Test
    fun `a file the book does not have is a change of files`() {
        val progress = record()
        primeManifest()

        val answer = save(write(baseVersion = H2g2Version, assetId = "123456"))

        assertThat(answer).isEqualTo(ApiResult.Success(PlaybackWriteResult.ContentChanged))
        assertThat(progress.writes).isEmpty()
    }

    @Test
    fun `an item without audio any more is not found`() {
        record()
        routes.answer(itemPath(H2g2Id), fixtureBody("item-asterix-expanded"))

        val answer = save(write(baseVersion = H2g2Version))

        assertThat((answer as ApiResult.Failure).error).isEqualTo(ApiError.NotFound)
    }

    @Test
    fun `after a write the profile's progress holds the new record, without reading the account again`() {
        routes.answer("/api/me", fixtureBody("me"))
        record()
        val before = runBlocking { rig.progress.readings() }
        assertThat(before.of(H2g2Id)!!.percent).isEqualTo(92)

        save(write(baseVersion = H2g2Version))

        val after = runBlocking { rig.progress.readings() }
        val expected = ((track5.startMs + 1_000) * 100.0 / manifest.timeline.totalMs).toInt()
        assertThat(after.of(H2g2Id)!!.percent).isEqualTo(expected)
        assertThat(after.of(H2g2Id)!!.lastUpdate)
            .isEqualTo(Instant.fromEpochMilliseconds(Captured.toEpochMilliseconds()))
        assertThat(routes.requests("/api/me")).hasSize(1)
    }

    @Test
    fun `a record created whose record cannot be read again is neither saved nor overtaken`() {
        val progress = ProgressRecord(routes, H2g2Id, record = null)
        progress.afterWrite = { null }

        val answer = save(write(baseVersion = null))

        assertThat(progress.writes).hasSize(1)
        assertThat((answer as ApiResult.Failure).error).isEqualTo(ApiError.Unexpected)
    }

    @Test
    fun `the place read back is the place written, to the millisecond, in every file`() {
        record()
        var version = H2g2Version

        manifest.timeline.tracks.forEachIndexed { index, track ->
            val positionMs = 1L + index * 333
            val answer = save(write(baseVersion = version, assetId = track.ino, positionMs = positionMs))
            val saved = ((answer as ApiResult.Success).value as PlaybackWriteResult.Saved).state
            version = saved.version

            assertThat(saved.assetId).isEqualTo(track.ino)
            assertThat(saved.positionMs).isEqualTo(positionMs)
        }
    }

    /** The player opened the book: its manifest is the one the profile keeps. */
    private fun primeManifest() {
        runBlocking { rig.audio.manifest(BookId(H2g2Id)) }
        assertThat(routes.requests(itemPath(H2g2Id))).hasSize(1)
    }
}
