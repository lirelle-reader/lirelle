package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.library.model.SaveOutcome
import app.tfdn.lirelle.core.library.model.SavedPosition
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.library.AbsRemote
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import app.tfdn.lirelle.source.audiobookshelf.listening.progressOrNull
import app.tfdn.lirelle.source.audiobookshelf.reading.dto.AbsEbookWriteDto
import java.time.Instant

/**
 * The ebook's places written to Audiobookshelf (spec 2026-11-29-069, §3). Audiobookshelf compares nothing on a
 * write: the last one wins whatever its date, and the record takes the date sent. So the record is read first.
 *
 * - The place the user is at now ([editedAt] null) is written, as the reading contract asks of a live place.
 * - A place sent late ([editedAt] set, the outbox's) is set aside ([SaveOutcome.Superseded]) when the ebook's place
 *   in the record moved since this profile last saw or wrote it ([versions]): its location and progress, not its
 *   date, which every audio write moves, so that a listening does not set a reading aside. A record the profile
 *   never saw since it was opened is judged by its date, as Kavita's: an ebook place dated after the place sent
 *   sets it aside. The record holding the very place sent is a write of this device whose answer was lost: saved.
 *
 * Only the ebook's fields are sent, dated when the place was reached. The write answers no record: over a record
 * that stood, the server keeps what was sent and the date sent, known without reading it again; a record the write
 * created is dated by the server, and read again. The profile's [progress] follows each write.
 */
internal class AbsEbookWrites(
    private val progress: AbsProgress,
    private val versions: AbsEbookVersions,
    private val now: () -> Instant,
) {

    /** Writes [place] in the record of [itemId], unless it is set aside or held already. */
    suspend fun save(remote: AbsRemote, itemId: String, place: AbsEbookPlace, editedAt: Instant?): SavedPosition {
        val standing = remote.progressOrNull(itemId)
        if (editedAt != null) heldOver(itemId, standing, place, editedAt)?.let { return it }
        val sent = AbsEbookWriteDto(
            ebookLocation = place.location,
            ebookProgress = place.progress,
            lastUpdate = (editedAt ?: now()).toEpochMilli(),
        )
        remote.api.saveEbookProgress(itemId, sent)
        versions.wrote(itemId, place.version)
        val written = if (standing == null) {
            // Taken, and gone before it could be read: neither saved nor set aside, as an answer lost on the way.
            remote.progressOrNull(itemId) ?: throw ApiErrorException(ApiError.Unexpected)
        } else {
            standing.with(sent)
        }
        progress.remember(written)
        return SavedPosition(SaveOutcome.Saved, written.lastUpdate?.let(Instant::ofEpochMilli))
    }

    /**
     * What a place sent late, reached at [editedAt], becomes without being written: saved when the record holds that
     * very place, set aside when the ebook's place moved since; null when it is to be written.
     */
    private fun heldOver(
        itemId: String,
        standing: AbsMediaProgressDto?,
        place: AbsEbookPlace,
        editedAt: Instant,
    ): SavedPosition? {
        val heldAt = standing?.lastUpdate?.let(Instant::ofEpochMilli)
        if (standing != null && standing.ebookLocation == place.location) {
            versions.saw(itemId, standing)
            return SavedPosition(SaveOutcome.Saved, heldAt)
        }
        val moved = versions.movedIn(itemId, standing)
            ?: (standing?.hasEbookPlace == true && heldAt?.isAfter(editedAt) == true)
        return if (moved) SavedPosition(SaveOutcome.Superseded, heldAt) else null
    }
}

/** This record once [sent] was written over it: the ebook's place and the date sent; the audio's as they were. */
private fun AbsMediaProgressDto.with(sent: AbsEbookWriteDto) =
    copy(ebookLocation = sent.ebookLocation, ebookProgress = sent.ebookProgress, lastUpdate = sent.lastUpdate)
