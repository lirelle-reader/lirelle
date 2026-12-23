package app.tfdn.lirelle.wear.storage

import app.tfdn.lirelle.core.watch.WatchListeningSession
import app.tfdn.lirelle.core.watch.WatchProgressUpdate
import app.tfdn.lirelle.core.watch.WatchProtocolJson
import app.tfdn.lirelle.core.watch.WatchWireMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * Durable Okio outbox on the Wear OS watch holding offline playback positions and listening sessions
 * until the paired phone acknowledges them with [WatchWireMessage.ProgressAck].
 */
class WatchProgressOutbox(
    private val rootDir: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    @Serializable
    private data class OutboxSnapshot(
        val updates: List<WatchProgressUpdate> = emptyList(),
        val sessions: List<WatchListeningSession> = emptyList(),
    )

    private val lock = Any()
    private val outboxPath: Path = rootDir / "progress_outbox.json"

    private var snapshot: OutboxSnapshot = load()

    private val _pendingCount = MutableStateFlow(snapshot.updates.size + snapshot.sessions.size)
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    /**
     * Records a new playback position update, superseding any earlier pending update for the same
     * `(profileId, bookId)` so the phone receives the freshest position without redundant churn.
     */
    fun enqueueUpdate(update: WatchProgressUpdate) = synchronized(lock) {
        val nextUpdates = snapshot.updates.filterNot {
            it.profileId == update.profileId && it.bookId == update.bookId
        } + update
        persistLocked(snapshot.copy(updates = nextUpdates))
    }

    /** Records a completed listening stretch, replacing any earlier entry with the same `sessionId`. */
    fun enqueueSession(session: WatchListeningSession) = synchronized(lock) {
        val nextSessions = snapshot.sessions.filterNot { it.sessionId == session.sessionId } + session
        persistLocked(snapshot.copy(sessions = nextSessions))
    }

    /** Returns a [WatchWireMessage.ProgressBatch] ready to send to the phone, or `null` if empty. */
    fun pendingBatch(): WatchWireMessage.ProgressBatch? = synchronized(lock) {
        if (snapshot.updates.isEmpty() && snapshot.sessions.isEmpty()) {
            null
        } else {
            WatchWireMessage.ProgressBatch(
                updates = snapshot.updates,
                sessions = snapshot.sessions,
            )
        }
    }

    /** Removes only the operation and session IDs explicitly acknowledged by the phone. */
    fun acknowledge(operationIds: Collection<String>, sessionIds: Collection<String>) = synchronized(lock) {
        val ackOps = operationIds.toSet()
        val ackSessions = sessionIds.toSet()
        val nextUpdates = snapshot.updates.filterNot { it.operationId in ackOps }
        val nextSessions = snapshot.sessions.filterNot { it.sessionId in ackSessions }
        persistLocked(OutboxSnapshot(updates = nextUpdates, sessions = nextSessions))
    }

    private fun load(): OutboxSnapshot {
        if (!fileSystem.exists(outboxPath)) return OutboxSnapshot()
        return try {
            val text = fileSystem.read(outboxPath) { readUtf8() }
            WatchProtocolJson.decodeFromString<OutboxSnapshot>(text)
        } catch (_: Exception) {
            OutboxSnapshot()
        }
    }

    private fun persistLocked(next: OutboxSnapshot) {
        fileSystem.createDirectories(rootDir)
        val tmp = rootDir / "progress_outbox.json.tmp"
        fileSystem.write(tmp) { writeUtf8(WatchProtocolJson.encodeToString(next)) }
        try {
            fileSystem.atomicMove(tmp, outboxPath)
        } catch (_: IOException) {
            if (fileSystem.exists(outboxPath)) fileSystem.delete(outboxPath)
            fileSystem.atomicMove(tmp, outboxPath)
        }
        snapshot = next
        _pendingCount.value = next.updates.size + next.sessions.size
    }
}
