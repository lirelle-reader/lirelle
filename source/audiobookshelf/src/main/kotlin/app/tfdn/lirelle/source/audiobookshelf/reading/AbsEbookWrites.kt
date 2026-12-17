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
import kotlin.time.Instant

/**
 * The ebook's places written to Audiobookshelf (spec 2026-11-29-069, §3). Audiobookshelf compares nothing on a
 * write: the last one wins whatever its date, and the record takes the date sent. So the record is read first.
 *
 * - The place the user is at now ([editedAt] null) is written, as the reading contract asks of a live place.
 * - A place sent late ([editedAt] set, the outbox's) is set aside ([SaveOutcome.Superseded]) when the record holds
 *   an ebook place this profile did not write, standing since after the place sent was reached ([versions]): the
 *   version is its location and progress, not the record's date, which every audio write moves, so that a
 *   listening does not set a reading aside. A version first seen is dated by the record, as Kavita's: an ebook
 *   place dated after the place sent sets it aside. A record without an ebook place sets nothing aside. The record
 *   holding the very place sent, its location and its progress ([AbsEbookPlace.version]), is a write of this
 *   device whose answer was lost: saved, unless it is the end of a book the record does not hold finished, which is
 *   written for its mark.
 *
 * Only the ebook's fields are sent, dated when the place was reached. The write answers no record: over a record
 * that stood, the server keeps what was sent and the date sent, known without reading it again; a record the write
 * created is dated by the server, and read again. The profile's [progress] follows each write.
 *
 * The end of the book (100 %) marks it finished, as Lirelle's other sources do: Audiobookshelf then sets a progress
 * of 1 and the date it was finished, and the record is read again. A book read again stays finished, as
 * Audiobookshelf's web reader leaves it: a place short of the end of a finished book is written with the ebook's
 * fields alone, which Audiobookshelf keeps without touching the mark (plan 069, Task 0), and the reader never clears
 * it.
 */
internal class AbsEbookWrites(
    private val progress: AbsProgress,
    private val versions: AbsEbookVersions,
    private val now: () -> Instant,
) {

    /** Writes [place] in the record of [itemId], unless it is set aside or held already. */
    suspend fun save(remote: AbsRemote, itemId: String, place: AbsEbookPlace, editedAt: Instant?): SavedPosition {
        val ticket = versions.ticket(itemId)
        val standing = remote.progressOrNull(itemId)
        if (editedAt != null) heldOver(itemId, standing, ticket, place, editedAt)?.let { return it }
        val sent = AbsEbookWriteDto(
            ebookLocation = place.location,
            ebookProgress = place.progress,
            lastUpdate = (editedAt ?: now()).toEpochMilliseconds(),
            isFinished = finishedMark(standing, place),
        )
        remote.api.saveEbookProgress(itemId, sent)
        // The server dates a record a write creates, and sets the finished mark with a date of its own.
        val written = if (standing == null || sent.isFinished != null) {
            // Taken, and gone before it could be read: neither saved nor set aside, as an answer lost on the way.
            remote.progressOrNull(itemId) ?: throw ApiErrorException(ApiError.Unexpected)
        } else {
            standing.with(sent)
        }
        val storedAt = written.lastUpdate?.let(Instant::fromEpochMilliseconds)
        versions.wrote(itemId, place.version, storedAt ?: now())
        progress.remember(written)
        return SavedPosition(SaveOutcome.Saved, storedAt)
    }

    /**
     * What a place sent late, reached at [editedAt], becomes without being written: saved when the record holds that
     * very place, set aside when the ebook's place stands elsewhere since after it was reached; null when it is to be
     * written. [ticket] is what the reading of [standing] set off with.
     */
    private suspend fun heldOver(
        itemId: String,
        standing: AbsMediaProgressDto?,
        ticket: Int,
        place: AbsEbookPlace,
        editedAt: Instant,
    ): SavedPosition? {
        val heldAt = standing?.lastUpdate?.let(Instant::fromEpochMilliseconds)
        val sight = versions.saw(itemId, standing, ticket)
        if (standing == null || !standing.hasEbookPlace) return null
        // The very place sent, its location and its progress: a write of this device whose answer was lost. Not the
        // end of a book the record does not hold finished: the write marks it.
        val held = standing.ebookVersion == place.version && finishedMark(standing, place) == null
        if (held) return SavedPosition(SaveOutcome.Saved, heldAt)
        val elsewhere = !sight.wrote && sight.since > editedAt
        return if (elsewhere) SavedPosition(SaveOutcome.Superseded, heldAt) else null
    }
}

/**
 * What a write says of the finished mark: `true` for the end of a book the record does not hold finished, which
 * Audiobookshelf then marks with its date and a progress of 1 (its web reader never does; Lirelle's other sources
 * mark the end); null otherwise, the mark left as it is: a book read again stays finished.
 */
private fun finishedMark(standing: AbsMediaProgressDto?, place: AbsEbookPlace): Boolean? =
    true.takeIf { place.end && standing?.isFinished != true }

/** This record once [sent] was written over it: the ebook's place and the date sent; the audio's as they were. */
private fun AbsMediaProgressDto.with(sent: AbsEbookWriteDto) =
    copy(ebookLocation = sent.ebookLocation, ebookProgress = sent.ebookProgress, lastUpdate = sent.lastUpdate)
