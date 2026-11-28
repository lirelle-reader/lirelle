package app.tfdn.lirelle.source.audiobookshelf.testing

import app.tfdn.lirelle.core.audio.position.ListeningSessionQueue
import app.tfdn.lirelle.core.audio.position.LocalPlayback
import app.tfdn.lirelle.core.audio.position.PlaybackOutbox
import app.tfdn.lirelle.core.audio.position.PlaybackStore
import app.tfdn.lirelle.core.audio.position.PlaybackWriteEvents
import app.tfdn.lirelle.core.audio.position.QueuedSession
import app.tfdn.lirelle.core.audio.position.WrittenPlace
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.PlaybackState
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout

/** How long a test waits for the flusher to tell what it did. */
private const val FlushMillis = 10_000L

/** How many places last written the app keeps of each book (`WrittenPlacesKept`). */
private const val PlacesKept = 8

/** The core's outbox of positions, kept in memory with its rules: one position per book, the latest. */
internal class MemoryPlaybackOutbox : PlaybackOutbox {
    private val positions = ConcurrentHashMap<BookId, LocalPlayback>()

    override suspend fun enqueue(p: LocalPlayback) {
        positions[p.bookId] = p
    }

    override suspend fun pending(): List<LocalPlayback> = positions.values.toList()

    override suspend fun markSent(p: LocalPlayback) {
        positions.remove(p.bookId, p)
    }

    override suspend fun replace(old: LocalPlayback, new: LocalPlayback) {
        positions.replace(old.bookId, old, new)
    }
}

/** The core's queue of listening sittings, kept in memory with its rules: the latest report of each sitting. */
internal class MemorySessionQueue : ListeningSessionQueue {
    private val sessions = CopyOnWriteArrayList<QueuedSession>()

    override suspend fun enqueue(fileId: FileId, report: ReadingSessionReport, bookId: BookId?) {
        sessions.removeAll { it.report.sessionId == report.sessionId }
        sessions += QueuedSession(fileId, report, bookId)
    }

    override suspend fun pending(): List<QueuedSession> = sessions.toList()

    override suspend fun markSent(session: QueuedSession) {
        sessions.remove(session)
    }
}

/** The core's store of what the device knows of each book's listening, kept in memory. */
internal class MemoryPlaybackStore : PlaybackStore {
    private val positions = ConcurrentHashMap<BookId, LocalPlayback>()
    private val versions = ConcurrentHashMap<BookId, String>()
    private val written = ConcurrentHashMap<BookId, Instant>()
    private val places = ConcurrentHashMap<BookId, List<WrittenPlace>>()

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
        val last = written[bookId]
        if (last == null || at.isAfter(last)) written[bookId] = at
        place?.let { places[bookId] = (places[bookId].orEmpty() - it + it).takeLast(PlacesKept) }
    }

    override suspend fun writtenPlaces(bookId: BookId): List<WrittenPlace> = places[bookId].orEmpty()
}

/** What the flusher told of each write, in order: `written <operation id>`, `dropped <operation id> <version>`. */
internal class ToldWrites : PlaybackWriteEvents {
    private val told = Channel<String>(Channel.UNLIMITED)

    override suspend fun written(position: LocalPlayback, acknowledged: Boolean) {
        told.send("written ${position.operationId}" + if (acknowledged) "" else " maybe")
    }

    override suspend fun dropped(position: LocalPlayback, server: PlaybackState?) {
        told.send("dropped ${position.operationId} ${server?.version}")
    }

    /** The next thing the flusher tells. */
    suspend fun next(): String = withTimeout(FlushMillis) { told.receive() }

    /** Nothing more was told. */
    fun none(): Boolean = told.tryReceive().isFailure
}
