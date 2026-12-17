package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.audio.position.ListeningConflicts
import app.tfdn.lirelle.core.audio.position.LocalPlayback
import app.tfdn.lirelle.core.audio.position.PlaybackFlusher
import app.tfdn.lirelle.core.audio.position.PlaybackWriteEvents
import app.tfdn.lirelle.core.audio.position.keepOurs
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ListeningRig
import app.tfdn.lirelle.source.audiobookshelf.testing.MemoryPlaybackOutbox
import app.tfdn.lirelle.source.audiobookshelf.testing.MemoryPlaybackStore
import app.tfdn.lirelle.source.audiobookshelf.testing.MemorySessionQueue
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.ToldWrites
import app.tfdn.lirelle.source.audiobookshelf.testing.bodyText
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemPath
import app.tfdn.lirelle.source.audiobookshelf.testing.progressPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedManifest
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.routeAnswer
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import kotlin.time.Clock as KotlinClock
import kotlin.time.toKotlinInstant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

private val Book = BookId(H2g2Id)

/** When this device took its first position. */
private val FirstAt: Instant = Instant.parse("2026-11-28T09:30:00.123456Z")

/** The route local sessions are sent to. */
private const val LocalAll = "/api/session/local-all"

/** How long a flush is given to do what it would do. */
private const val SettleMillis = 300L

/** The version of the recorded record of H2G2: its `lastUpdate`, as text. */
private const val H2g2Version = "1795697669090"

/**
 * The core's outbox ([PlaybackFlusher]) sending positions through the Audiobookshelf source, against a server that
 * keeps the record as Audiobookshelf does: each write is read before it is made, and a record whose date moved since
 * is overtaken. A listening sitting leaves a record alone, place and date, when this device wrote during it (it goes
 * just older than the record); one over a record older than the sitting moves its date and keeps its place: the next
 * position is overtaken once, found at this device's own place, and resent. Another app's place is offered, and the
 * book's sittings wait for the answer, so that the device's write goes before them.
 */
class AbsPlaybackFlusherTest {

    private val server = MockWebServer()
    private lateinit var routes: LibraryRoutes
    private lateinit var rig: ListeningRig
    private lateinit var record: ProgressRecord
    private val manifest = recordedManifest()
    private val track5 = manifest.timeline.tracks[4]
    private val outbox = MemoryPlaybackOutbox()
    private val store = MemoryPlaybackStore()
    private val told = ToldWrites()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var flusher: PlaybackFlusher

    @Before
    fun setUp() {
        server.start()
        routes = LibraryRoutes(server)
        routes.answer(itemPath(H2g2Id), fixtureBody("item-h2g2-expanded"))
        record = ProgressRecord(routes, H2g2Id, recordedRecord("progress-h2g2"))
        rig = ListeningRig(server)
        flusher = PlaybackFlusher(outbox, store, rig.audio, scope, ReadingChanges()).also { it.writes = told }
        runBlocking { store.setKnownVersion(Book, H2g2Version) }
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    /** A position [secondsLater] after the first, [positionMs] into the fifth file, made over the known version. */
    private fun position(operation: String, secondsLater: Long, positionMs: Long) = runBlocking {
        LocalPlayback(
            bookId = Book,
            assetId = track5.ino,
            positionMs = positionMs,
            bookTimeMs = track5.startMs + positionMs,
            at = FirstAt.plusSeconds(secondsLater).toKotlinInstant(),
            operationId = operation,
            baseVersion = store.knownVersion(Book),
            contentVersion = manifest.audio.contentVersion,
        )
    }

    private fun send(position: LocalPlayback): String = runBlocking {
        outbox.enqueue(position)
        flusher.kick()
        told.next()
    }

    private fun writtenSeconds(index: Int) = record.writes[index].getValue("currentTime").jsonPrimitive.double

    @Test
    fun `after a sitting moved the record's date the next position is overtaken once, found ours, and resent`() {
        assertThat(send(position("op-1", secondsLater = 0, positionMs = 1_000))).isEqualTo("written op-1")
        // A sitting over a record older than itself, reported five minutes on and dated then, at the place the record
        // holds (this device's last write).
        val sittingAt = FirstAt.plusSeconds(300).toEpochMilli()
        record.record = record.record!!.with("lastUpdate", JsonPrimitive(sittingAt))
        val asked = routes.requests(progressPath(H2g2Id)).size

        // At 1.5x the place is far more than 5 s from the sitting's: only this device's written place tells it.
        val second = position("op-2", secondsLater = 305, positionMs = 1_000 + 457_500)
        assertThat(send(second)).isEqualTo("written op-2")

        assertThat(record.writes).hasSize(2)
        assertThat(writtenSeconds(1)).isEqualTo((track5.startMs + 458_500) / 1000.0)
        assertThat(routes.requests(progressPath(H2g2Id)).drop(asked).map { it.method })
            // Overtaken, the state read, then resent over the sitting's version: read and written.
            .containsExactly("GET", "GET", "GET", "PATCH").inOrder()
        assertThat(runBlocking { store.knownVersion(Book) }).isEqualTo(second.at.toEpochMilliseconds().toString())
        assertThat(told.none()).isTrue()
    }

    /**
     * The server's rule for a local session, as seen on 2.38.0: one older than the record is kept in the history but
     * leaves the record alone (`progressSynced: false`); a newer one moves the record's place and date to its own.
     */
    private fun answerSittingsAsTheServer() {
        routes.answer(LocalAll) { request ->
            val sent = Json.parseToJsonElement(request.bodyText()).jsonObject
                .getValue("sessions").jsonArray.single().jsonObject
            val updatedAt = sent.getValue("updatedAt").jsonPrimitive.long
            val synced = updatedAt > record.record!!.getValue("lastUpdate").jsonPrimitive.long
            if (synced) {
                record.record = record.record!!
                    .with("currentTime", sent.getValue("currentTime"))
                    .with("lastUpdate", JsonPrimitive(updatedAt))
            }
            val id = sent.getValue("id").jsonPrimitive.content
            routeAnswer("""{"results":[{"id":"$id","success":true,"progressSynced":$synced}]}""")
        }
    }

    /** A sitting that began five minutes before the first position and ended five minutes after it, at 5.6 %. */
    private fun sendSitting() {
        val sitting = ReadingSessionReport(
            sessionId = "6f1e2c1a-3b5d-4a8e-9d0c-1a2b3c4d5e6f",
            startedAt = FirstAt.minusSeconds(300),
            endedAt = FirstAt.plusSeconds(300),
            activeSeconds = 590,
            progressDelta = 3.3,
            endPercent = 5.6,
        )
        val result = runBlocking { rig.audio.saveListeningSession(FileId(H2g2Id + ":" + track5.ino), sitting) }
        assertThat(result).isEqualTo(ApiResult.Success(Unit))
    }

    @Test
    fun `a real sitting sent between two positions leaves the record alone, and the next position goes at once`() {
        assertThat(send(position("op-1", secondsLater = 0, positionMs = 1_000))).isEqualTo("written op-1")
        answerSittingsAsTheServer()
        val before = record.record

        // The sitting ends at 5.6 %, far from the place this device wrote, and after that write.
        sendSitting()

        // Neither the place nor the date moved: the sitting went just older than the record.
        assertThat(record.record).isEqualTo(before)
        val asked = routes.requests(progressPath(H2g2Id)).size

        val second = position("op-2", secondsLater = 305, positionMs = 1_000 + 457_500)
        assertThat(send(second)).isEqualTo("written op-2")

        assertThat(record.writes).hasSize(2)
        // Read and written: no overtaken round.
        assertThat(routes.requests(progressPath(H2g2Id)).drop(asked).map { it.method })
            .containsExactly("GET", "PATCH").inOrder()
        assertThat(told.none()).isTrue()
    }

    /** The core's conflicts over [store] and [outbox], told what the flusher tells, which [told] hears too. */
    private fun conflictsHeard(): ListeningConflicts {
        val clock = object : KotlinClock {
            override fun now() = FirstAt.plusSeconds(400).toKotlinInstant()
        }
        val conflicts = ListeningConflicts(store, outbox, clock) {
            flusher.kick()
        }
        flusher.writes = object : PlaybackWriteEvents by conflicts {
            override suspend fun written(position: LocalPlayback, acknowledged: Boolean) {
                conflicts.written(position, acknowledged)
                told.written(position, acknowledged)
            }

            override suspend fun dropped(position: LocalPlayback, server: PlaybackState?) {
                conflicts.dropped(position, server)
                told.dropped(position, server)
            }
        }
        return conflicts
    }

    /** Another app writes its place Q a minute after the first position: version W, as text. */
    private fun anotherAppWrites(): String {
        val otherAt = FirstAt.plusSeconds(60).toEpochMilli()
        record.record = record.record!!
            .with("currentTime", JsonPrimitive(9_000.0))
            .with("lastUpdate", JsonPrimitive(otherAt))
        return otherAt.toString()
    }

    @Test
    fun `a sitting sent while another app's place is offered does not undo the user's answer`() {
        val conflicts = conflictsHeard()
        answerSittingsAsTheServer()
        assertThat(send(position("op-1", secondsLater = 0, positionMs = 1_000))).isEqualTo("written op-1")
        val other = anotherAppWrites()
        val latest = position("op-2", secondsLater = 90, positionMs = 91_000)
        runBlocking { store.put(latest) }
        assertThat(send(latest)).isEqualTo("dropped op-2 $other")
        assertThat(conflicts.standing.value.keys).containsExactly(Book)

        // A sitting that began before W, sent to the source straight away.
        sendSitting()

        // "Ignore": the device's place is written over W.
        runBlocking { conflicts.keepOurs(Book, other) }
        assertThat(runBlocking { told.next() }).startsWith("written ")

        assertThat(record.writes).hasSize(2)
        assertThat(writtenSeconds(1)).isEqualTo((track5.startMs + 91_000) / 1000.0)
        assertThat(conflicts.standing.value).isEmpty()
        assertThat(told.none()).isTrue()
    }

    @Test
    fun `a sitting begun after another app's place waits for the answer, then leaves the record alone`() {
        val sittings = MemorySessionQueue()
        flusher.sessions = sittings
        val conflicts = conflictsHeard()
        answerSittingsAsTheServer()
        assertThat(send(position("op-1", secondsLater = 0, positionMs = 1_000))).isEqualTo("written op-1")
        // The user listened in Audiobookshelf's app (W), then opens Lirelle and listens: the offer comes.
        val other = anotherAppWrites()
        val latest = position("op-2", secondsLater = 130, positionMs = 131_000)
        runBlocking { store.put(latest) }
        assertThat(send(latest)).isEqualTo("dropped op-2 $other")

        // Lirelle's sitting, begun after W, is reported while the offer waits: it is held back.
        val sitting = ReadingSessionReport(
            sessionId = "0b7a4c2e-8f1d-4e6a-b3c5-9d8e7f6a5b4c",
            startedAt = FirstAt.plusSeconds(120),
            endedAt = FirstAt.plusSeconds(300),
            activeSeconds = 180,
            progressDelta = 1.0,
            endPercent = 5.6,
        )
        runBlocking {
            sittings.enqueue(FileId(H2g2Id + ":" + track5.ino), sitting, Book)
            flusher.kick()
            delay(SettleMillis)
        }
        assertThat(routes.requests(LocalAll)).isEmpty()
        assertThat(record.record!!.getValue("lastUpdate").jsonPrimitive.content).isEqualTo(other)

        // "Ignore": the device's place is written over W, then the sitting goes.
        runBlocking { conflicts.keepOurs(Book, other) }
        assertThat(runBlocking { told.next() }).startsWith("written ")
        val written = record.record
        runBlocking { withTimeout(SettleMillis * 20) { while (sittings.pending().isNotEmpty()) delay(20) } }

        assertThat(routes.requests(LocalAll)).hasSize(1)
        // Dated before the device's write, it was only counted: the record is the device's, place and date.
        assertThat(record.record).isEqualTo(written)
        assertThat(record.writes).hasSize(2)
        assertThat(conflicts.standing.value).isEmpty()
        assertThat(told.none()).isTrue()
    }

    @Test
    fun `another app's place written since is not overwritten, the position is dropped and that place offered`() {
        assertThat(send(position("op-1", secondsLater = 0, positionMs = 1_000))).isEqualTo("written op-1")
        val otherAt = FirstAt.plusSeconds(60).toEpochMilli()
        record.record = record.record!!
            .with("currentTime", JsonPrimitive(9_000.0))
            .with("lastUpdate", JsonPrimitive(otherAt))

        assertThat(send(position("op-2", secondsLater = 30, positionMs = 31_000)))
            .isEqualTo("dropped op-2 $otherAt")

        assertThat(record.writes).hasSize(1)
    }

    @Test
    fun `another app's place within 5 s of the position is followed, the position resent on it and nothing offered`() {
        assertThat(send(position("op-1", secondsLater = 0, positionMs = 1_000))).isEqualTo("written op-1")
        val otherAt = FirstAt.plusSeconds(60).toEpochMilli()
        record.record = record.record!!
            .with("currentTime", JsonPrimitive((track5.startMs + 29_000) / 1000.0))
            .with("lastUpdate", JsonPrimitive(otherAt))

        assertThat(send(position("op-2", secondsLater = 30, positionMs = 31_000))).isEqualTo("written op-2")

        assertThat(record.writes).hasSize(2)
    }
}
