package app.tfdn.lirelle.core.audio.position

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.tfdn.lirelle.core.audio.store.JsonValue
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.AudioRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.reader.sync.RetryPolicy
import javax.inject.Inject

/**
 * A listening session waiting to be declared, for the file that was heard, of the book [bookId]: null for one queued
 * before sittings knew their book, sent as ever.
 */
data class QueuedSession(val fileId: FileId, val report: ReadingSessionReport, val bookId: BookId? = null)

/**
 * The listening sessions still to reach the server, kept across restarts. A session is declared again as it
 * goes on (same id, longer): only its latest report waits.
 */
interface ListeningSessionQueue {
    /** Replaces what waits with the same session id. */
    suspend fun enqueue(fileId: FileId, report: ReadingSessionReport, bookId: BookId? = null)

    /** What waits, oldest first. */
    suspend fun pending(): List<QueuedSession>

    /** Removes [session] if it is still exactly what waits: a longer report enqueued meanwhile stays. */
    suspend fun markSent(session: QueuedSession)
}

/**
 * This queue for a profile whose source can do [capabilities] (spec 2c): without reading sessions, no listening
 * session is queued, so none is declared.
 */
fun ListeningSessionQueue.forSource(capabilities: SourceCapabilities): ListeningSessionQueue =
    if (capabilities.readingSessions) this else WithoutListeningSessions(this)

private class WithoutListeningSessions(queue: ListeningSessionQueue) : ListeningSessionQueue by queue {
    override suspend fun enqueue(fileId: FileId, report: ReadingSessionReport, bookId: BookId?) = Unit
}

class DataStoreListeningSessionQueue(dataStore: DataStore<Preferences>) : ListeningSessionQueue {
    private val value =
        JsonValue(dataStore, "listening_sessions", StoredSessionQueue.serializer(), StoredSessionQueue())

    override suspend fun enqueue(fileId: FileId, report: ReadingSessionReport, bookId: BookId?) {
        val stored = StoredSession.of(QueuedSession(fileId, report, bookId))
        value.change { queue ->
            queue.copy(sessions = queue.sessions.filterNot { it.sessionId == report.sessionId } + stored)
        }
    }

    override suspend fun pending(): List<QueuedSession> = value.read().sessions.map { it.queued() }

    override suspend fun markSent(session: QueuedSession) =
        value.change { queue -> queue.copy(sessions = queue.sessions - StoredSession.of(session)) }
}

/** Queues a listening session and has it sent with the positions, after them. */
class ListeningSessionSender @Inject constructor(
    private val queue: ListeningSessionQueue,
    private val flusher: PlaybackFlusher,
) {
    /** [report], heard in [fileId] of the book [bookId], which holds it back while its place is offered. */
    suspend fun send(bookId: BookId, fileId: FileId, report: ReadingSessionReport) {
        queue.enqueue(fileId, report, bookId)
        flusher.kick()
    }
}

/**
 * Declares what the [ListeningSessionQueue] holds, for the [PlaybackFlusher], with its rules for failures:
 * no network or a failing server waits for the next round, a book or file the server no longer has is given
 * up, an ended session stops the round, anything else is given up after [RetryPolicy.unclearAttempts].
 *
 * A sitting of a book whose positions are held back ([holds]: another app's place in it is offered) waits, not
 * counted as a failure, and goes in a round after the answer, which asks for one. Sent meanwhile, a sitting could
 * move the server's state the answer is made over (Audiobookshelf dates its record by a newer sitting), and the same
 * place would be offered again; after the answer, the device's own write goes first. A sitting queued before
 * sittings knew their book goes as ever.
 */
internal class SessionSender(
    private val queue: ListeningSessionQueue,
    private val repository: AudioRepository,
    policy: RetryPolicy,
) {
    private val failures = UnclearFailures<String>(policy)

    /** True when something is left worth another round; a sitting held back by [holds] waits for a kick. */
    suspend fun sendAll(holds: suspend (BookId) -> Boolean): Boolean {
        var again = false
        for (session in queue.pending()) {
            if (session.bookId?.let { holds(it) } == true) continue
            val result = repository.saveListeningSession(session.fileId, session.report)
            val error = (result as? ApiResult.Failure)?.error
            // Sent, or given up.
            when (error?.let { failures.verdict(session.report.sessionId, it) }) {
                null, AfterFailure.GiveUp -> queue.markSent(session)
                AfterFailure.Retry -> again = true
                AfterFailure.Stop -> return false
            }
        }
        return again
    }
}
