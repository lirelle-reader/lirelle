package app.tfdn.lirelle.core.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.CawpileRatingResult
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.library.model.FinishedReading
import app.tfdn.lirelle.core.library.model.NarrationPlace
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.ReadingPosition
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.library.model.SaveOutcome
import app.tfdn.lirelle.core.library.model.SavedPosition
import app.tfdn.lirelle.core.library.model.VolumeGroup
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlin.time.Instant
import okio.BufferedSink

/** What the reader asks the server and tells it. Percentages go from 0 to 100, as on the server. */
@Suppress("TooManyFunctions")
interface ReaderRepository {
    /** A file never opened is at 0, with no place and no date. */
    suspend fun position(fileId: FileId): ApiResult<ReadingPosition>

    /**
     * The server takes any saved position above 0 as "the user is reading this book".
     *
     * @param editedAt when the position was made, for one that is sent late: the server then sets
     * it aside ([SaveOutcome.Superseded]) if it holds a newer one. Null for the position the user
     * is at right now, which always lands: the server compares [editedAt] with its own clock, and a
     * device whose clock is a little behind must not have its live position refused.
     * @param page the page of a file read by pages (a comic), which has no [cfi]; null for a book.
     */
    suspend fun savePosition(
        fileId: FileId,
        cfi: String?,
        percent: Double,
        editedAt: Instant? = null,
        page: Int? = null,
    ): ApiResult<SavedPosition>

    /**
     * The place of the narration of a read-along book, written like [savePosition] (same [editedAt] rule, same
     * answer), but with no text part: the text position is left as it is.
     */
    suspend fun saveNarration(
        fileId: FileId,
        place: NarrationPlace,
        percent: Double,
        editedAt: Instant? = null,
    ): ApiResult<SavedPosition>

    /** The server silently drops a session of less than 10 seconds. */
    suspend fun saveSession(fileId: FileId, session: ReadingSessionReport): ApiResult<Unit>

    /** The id of the newest finished reading of the book, or null when there is none yet. */
    suspend fun finishedReadingId(bookId: BookId): ApiResult<ReadId?> = when (val reading = finishedReading(bookId)) {
        is ApiResult.Failure -> reading
        is ApiResult.Success -> ApiResult.Success(reading.value?.id)
    }

    /** The newest finished reading of the book, with when it was last written and its rating; null when none. */
    suspend fun finishedReading(bookId: BookId): ApiResult<FinishedReading?>

    /** [rating] from `0.5` to `5` (or `1` to `5` without half-star support), or null to remove it. */
    suspend fun rate(readingId: ReadId, rating: Float?): ApiResult<Unit>

    /** Sets or clears the reader's personal rating for a book directly; returns the stored rating. */
    suspend fun rateBook(bookId: BookId, rating: Float?): ApiResult<Float?> = ApiResult.Failure(ApiError.NotFound)

    /** Whether the connected server accepts half-star increments (`0.5..5`) when rating. */
    suspend fun supportsHalfStarRatings(): Boolean = false

    /** Whether CAWPILE ratings are available for the signed-in account on the connected server. */
    suspend fun supportsCawpileRatings(): Boolean = false

    /** Whether the connected server converts CAWPILE scores into half-stars (`cawpile-half-stars`). */
    suspend fun supportsCawpileHalfStars(): Boolean = false

    /** Saves a CAWPILE rating on a book and returns the updated star rating and CAWPILE rating. */
    suspend fun saveBookCawpile(
        bookId: BookId,
        variant: CawpileVariant,
        scores: CawpileScores,
    ): ApiResult<CawpileRatingResult> = ApiResult.Failure(ApiError.NotFound)

    /** Deletes a book's CAWPILE rating (leaving its star rating intact) and returns the updated values. */
    suspend fun deleteBookCawpile(bookId: BookId): ApiResult<CawpileRatingResult> =
        ApiResult.Failure(ApiError.NotFound)

    /** Saves a CAWPILE rating on a reading attempt and returns the updated star rating and CAWPILE rating. */
    suspend fun saveReadCawpile(
        readingId: ReadId,
        variant: CawpileVariant,
        scores: CawpileScores,
    ): ApiResult<CawpileRatingResult> = ApiResult.Failure(ApiError.NotFound)

    /** Deletes a reading attempt's CAWPILE rating and returns the updated values. */
    suspend fun deleteReadCawpile(readingId: ReadId): ApiResult<CawpileRatingResult> =
        ApiResult.Failure(ApiError.NotFound)

    suspend fun nextVolume(
        seriesId: SeriesId,
        bookId: BookId,
        group: VolumeGroup = VolumeGroup.Epub,
    ): ApiResult<NextVolume?>

    /**
     * The absolute URL of a file's content, for a download kept on the device: the file as it is, or the
     * read-along EPUB without its audio when [audioless]. Null only when the profile has no server to give. Where
     * a file is served is the source's to say.
     */
    fun fileUrl(fileId: FileId, audioless: Boolean): String?

    /**
     * Streams the file into [sink]; the audio-less variant when [audioless].
     *
     * [sink] is neither closed nor cleaned up: after a failure or a cancellation it holds the
     * start of the file, and removing that is the caller's business. [onProgress] is called on
     * the thread that copies, once per block read.
     */
    suspend fun download(
        fileId: FileId,
        audioless: Boolean,
        sink: BufferedSink,
        onProgress: (DownloadProgress) -> Unit,
    ): ApiResult<Unit>
}
