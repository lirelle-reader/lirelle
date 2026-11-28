package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.audio.position.LocalPlayback
import app.tfdn.lirelle.core.audio.position.PlaybackFlusher
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.source.audiobookshelf.testing.H2g2Id
import app.tfdn.lirelle.source.audiobookshelf.testing.LibraryRoutes
import app.tfdn.lirelle.source.audiobookshelf.testing.ListeningRig
import app.tfdn.lirelle.source.audiobookshelf.testing.MemoryPlaybackOutbox
import app.tfdn.lirelle.source.audiobookshelf.testing.MemoryPlaybackStore
import app.tfdn.lirelle.source.audiobookshelf.testing.ProgressRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.ToldWrites
import app.tfdn.lirelle.source.audiobookshelf.testing.fixtureBody
import app.tfdn.lirelle.source.audiobookshelf.testing.itemPath
import app.tfdn.lirelle.source.audiobookshelf.testing.progressPath
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedManifest
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedRecord
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

private val Book = BookId(H2g2Id)

/** When this device took its first position. */
private val FirstAt: Instant = Instant.parse("2026-11-28T09:30:00.123456Z")

/** The version of the recorded record of H2G2: its `lastUpdate`, as text. */
private const val H2g2Version = "1795697669090"

/**
 * The core's outbox ([PlaybackFlusher]) sending positions through the Audiobookshelf source, against a server that
 * keeps the record as Audiobookshelf does: each write is read before it is made, and a record whose date moved since
 * is overtaken. A listening sitting moves the record's date and keeps this device's place (plan 068, Task 4): the next
 * position is overtaken once, found at this device's own place, and resent; another app's place is offered.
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
            at = FirstAt.plusSeconds(secondsLater),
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
        // A sitting reported five minutes on, dated then, at the place the record holds (this device's last write).
        val sittingAt = FirstAt.plusSeconds(300).toEpochMilli()
        record.record = record.record!!.with("lastUpdate", JsonPrimitive(sittingAt))
        val asked = routes.requests(progressPath(H2g2Id)).size

        // At 1.5x the place is far more than 5 s from the sitting's: only this device's written place tells it.
        val second = position("op-2", secondsLater = 305, positionMs = 1_000 + 457_500)
        assertThat(send(second)).isEqualTo("written op-2")

        assertThat(record.writes).hasSize(2)
        assertThat(writtenSeconds(1)).isEqualTo((track5.startMs + 458_500) / 1000.0)
        assertThat(routes.requests(progressPath(H2g2Id)).drop(asked).map { it.method })
            // Overtaken, the state read, then resent over the sitting's version: read, written, read again.
            .containsExactly("GET", "GET", "GET", "PATCH", "GET").inOrder()
        assertThat(runBlocking { store.knownVersion(Book) }).isEqualTo(second.at.toEpochMilli().toString())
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
