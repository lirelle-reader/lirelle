package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.library.model.FinishedReading
import app.tfdn.lirelle.core.library.model.NarrationPlace
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.ReadingPosition
import app.tfdn.lirelle.core.library.model.ReadingSessionReport
import app.tfdn.lirelle.core.library.model.SavedPosition
import app.tfdn.lirelle.core.library.model.VolumeGroup
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.library.AbsFormats
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProfileServer
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProgress
import app.tfdn.lirelle.source.audiobookshelf.library.NotFound
import app.tfdn.lirelle.source.audiobookshelf.library.absId
import app.tfdn.lirelle.source.audiobookshelf.library.absItemFile
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsNextVolume
import app.tfdn.lirelle.source.audiobookshelf.listening.progressOrNull
import app.tfdn.lirelle.source.audiobookshelf.network.AbsApis
import java.io.OutputStream
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * An Audiobookshelf profile's reading of its ebooks, on its [server] (spec 2026-11-29-069): the place of an item's
 * primary ebook, read from the account's progress record, which #68's audio shares, and written there as
 * Audiobookshelf's web reader writes it, read first: a place sent late is written only over the ebook version it was
 * made on. Its file is the item's primary ebook, fetched whole. Audiobookshelf keeps no reading session (a session is
 * accepted and dropped), no narration, no rating, and the next volume is the series' next book with an ebook the
 * asking reader opens.
 *
 * @param progress the account's progress, which follows each place written.
 * @param sights where the profile keeps what it knows of its ebooks' places, between two openings.
 * @param files the ebooks' files on the profile's client for long transfers.
 * @param now when the device says it is: the date of the place the user is at.
 */
internal class AbsReader(
    private val server: AbsProfileServer,
    progress: AbsProgress,
    sights: AbsEbookSightStore,
    private val files: AbsApis<AbsEbookFileApi>,
    now: () -> Instant = Clock.System::now,
) : ReaderRepository {

    private val versions = AbsEbookVersions(sights, now)
    private val writes = AbsEbookWrites(progress, versions, now)

    /**
     * The place the record holds, dated when its ebook version stands from; that version is the one a place sent late
     * is then written over.
     */
    override suspend fun position(fileId: FileId): ApiResult<ReadingPosition> {
        val file = fileId.absItemFile() ?: return NotFound
        return server.call { remote ->
            val ticket = versions.ticket(file.itemId)
            val record = remote.progressOrNull(file.itemId)
            record.readingPosition(fileId, versions.saw(file.itemId, record, ticket).since)
        }
    }

    /**
     * The place, written as Audiobookshelf's web readers write it ([AbsEbookPlace]) after the record is read
     * ([AbsEbookWrites]). A place with neither a CFI nor a page is none the server can keep: not found, and dropped.
     */
    override suspend fun savePosition(
        fileId: FileId,
        cfi: String?,
        percent: Double,
        editedAt: Instant?,
        page: Int?,
    ): ApiResult<SavedPosition> {
        val file = fileId.absItemFile() ?: return NotFound
        val place = AbsEbookPlace.of(cfi, percent, page) ?: return NotFound
        return server.call { remote -> writes.save(remote, file.itemId, place, editedAt) }
    }

    override suspend fun saveNarration(
        fileId: FileId,
        place: NarrationPlace,
        percent: Double,
        editedAt: Instant?,
    ): ApiResult<SavedPosition> = NotFound

    /** Accepted and dropped: Audiobookshelf keeps no trace of reading, and the sessions are on for listening. */
    override suspend fun saveSession(fileId: FileId, session: ReadingSessionReport): ApiResult<Unit> =
        ApiResult.Success(Unit)

    override suspend fun finishedReading(bookId: BookId): ApiResult<FinishedReading?> = ApiResult.Success(null)

    override suspend fun rate(readingId: ReadId, rating: Float?): ApiResult<Unit> = NotFound

    /**
     * The next book of the series with an ebook the asking reader opens: the book reader's (EPUB, MOBI, AZW3) at the
     * end of a book, which opens the next one's page; the page reader's (PDF) at the end of a PDF
     * ([VolumeGroup.Comics]), which opens the next one in its own place. A comic is never one: it is not read.
     */
    override suspend fun nextVolume(seriesId: SeriesId, bookId: BookId, group: VolumeGroup): ApiResult<NextVolume?> {
        val series = seriesId.absId ?: return NotFound
        val itemId = bookId.absId ?: return NotFound
        val formats = if (group == VolumeGroup.Comics) AbsFormats.PagedEbooks else AbsFormats.ReflowableEbooks
        return server.call { remote ->
            AbsNextVolume.of(remote, series, itemId) { AbsFormats.ebookFormat(it) in formats }
        }
    }

    /**
     * The item's ebook route on the session's server, where the profile's authorizer gives the bearer; no token in
     * it. There is no read-along: [audioless] changes nothing.
     */
    override fun fileUrl(fileId: FileId, audioless: Boolean): String? {
        val file = fileId.absItemFile() ?: return null
        return server.serverUrl() + "/api/items/" + file.itemId + "/ebook"
    }

    override suspend fun download(
        fileId: FileId,
        audioless: Boolean,
        sink: OutputStream,
        onProgress: (DownloadProgress) -> Unit,
    ): ApiResult<Unit> {
        val file = fileId.absItemFile() ?: return NotFound
        return server.call {
            AbsEbookDownload.fetch(files.forServer(server.serverUrl()), file.itemId, sink, onProgress)
        }
    }
}
