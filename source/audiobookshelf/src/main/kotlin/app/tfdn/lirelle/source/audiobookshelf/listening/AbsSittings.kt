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
     * and its statistics; sent again (same id, longer), it updates the same row. A session newer than the record also
     * moves the record's place and date, and every sitting moves its date. Its place is the one the record holds,
     * exactly as read just before (this device's last write): the date moves alone, and the outbox recognises its
     * own place when its next position is overtaken (plan 068, Task 4). The sitting's end only places a book that has
     * no record yet.
     */
    suspend fun send(remote: AbsRemote, itemId: String, session: ReadingSessionReport) {
        val manifest = manifests.current(remote, itemId) ?: throw ApiErrorException(ApiError.NotFound)
        val totalSeconds = manifest.timeline.totalMs.seconds()
        val place = remote.progressOrNull(itemId)?.currentTime
            ?: ((session.endPercent ?: 0.0).coerceIn(0.0, Percent) / Percent * totalSeconds)
        val sent = AbsLocalSessionDto(
            id = session.sessionId,
            libraryItemId = itemId,
            mediaType = BookMediaType,
            displayTitle = manifest.audio.title,
            displayAuthor = manifest.audio.authors.joinToString(", "),
            duration = totalSeconds,
            playMethod = LocalPlayMethod,
            mediaPlayer = ClientName,
            startedAt = session.startedAt.toEpochMilli(),
            updatedAt = session.endedAt.toEpochMilli(),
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
