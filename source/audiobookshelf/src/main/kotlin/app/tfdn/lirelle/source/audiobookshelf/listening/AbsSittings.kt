package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.source.audiobookshelf.library.AbsRemote
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsLocalSessionDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsLocalSessionsDto

private const val Percent = 100.0

/** The media type of a book's session. */
private const val BookMediaType = "book"

/** Audiobookshelf's play method for a session played on the device (`PlayMethod.LOCAL`). */
private const val LocalPlayMethod = 3

/** Sends the listening sittings of the profile's device to Audiobookshelf, with that [device]'s info. */
internal class AbsSittings(private val manifests: AbsManifests, private val device: AbsDevice) {

    /**
     * Sends [session], heard on the item [itemId], as one of Audiobookshelf's local sessions, which feed its history
     * and its statistics; sent again (same id, longer), it updates the same row.
     *
     * The server compares dates on this route alone: a session newer than the record moves the record's place and
     * date to its own, an older one is counted all the same (`progressSynced: false`) and leaves the record alone. A
     * sitting must never move a record that stands: its date is the version the outbox writes over, and the user's
     * answer to another app's place is made over that version while the core, which holds the book's positions back
     * meanwhile, still sends sittings. Moved, the answer would be overtaken, and the same place offered again at each
     * sitting. So over a record dated during the sitting (this device, or another app, wrote while it went on) the
     * session ends 1 ms before the record, or at its own end when that is earlier still: older, it is only counted.
     * Over a record dated before the sitting began, no end can be older without coming before its start: the sitting
     * ends at its own end and moves the record's date alone, at the record's own place, exactly as read just before
     * (this device's last write, which the outbox recognises when its next position is overtaken, plan 068, Task 4).
     * The sitting's end percentage only places a book that has no record yet.
     */
    suspend fun send(remote: AbsRemote, itemId: String, session: ReadingSessionReport) {
        val manifest = manifests.current(remote, itemId) ?: throw ApiErrorException(ApiError.NotFound)
        val totalSeconds = manifest.timeline.totalMs.seconds()
        val record = remote.progressOrNull(itemId)
        val place = record?.currentTime
            ?: ((session.endPercent ?: 0.0).coerceIn(0.0, Percent) / Percent * totalSeconds)
        val startedAt = session.startedAt.toEpochMilliseconds()
        val endedAt = session.endedAt.toEpochMilliseconds()
        val justBeforeRecord = record?.lastUpdate?.minus(1)?.takeIf { it >= startedAt }
        val updatedAt = justBeforeRecord?.coerceAtMost(endedAt) ?: endedAt
        val sent = AbsLocalSessionDto(
            id = session.sessionId,
            libraryItemId = itemId,
            mediaType = BookMediaType,
            displayTitle = manifest.audio.title,
            displayAuthor = manifest.audio.authors.joinToString(", "),
            duration = totalSeconds,
            playMethod = LocalPlayMethod,
            mediaPlayer = ClientName,
            startedAt = startedAt,
            updatedAt = updatedAt,
            timeListening = session.activeSeconds.coerceAtLeast(0).toDouble(),
            currentTime = place,
        )
        val answer = remote.api.localSessions(AbsLocalSessionsDto(listOf(sent), device.info()))
        // The server's error text is never read: a refusal is a failure the queue tries again as an unclear one.
        if (answer.results.firstOrNull { it.id == session.sessionId }?.success != true) {
            throw ApiErrorException(ApiError.Unexpected)
        }
    }
}
