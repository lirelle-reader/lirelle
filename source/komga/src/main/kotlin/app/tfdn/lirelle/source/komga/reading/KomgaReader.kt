package app.tfdn.lirelle.source.komga.reading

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
import app.tfdn.lirelle.core.library.model.SaveOutcome
import app.tfdn.lirelle.core.library.model.SavedPosition
import app.tfdn.lirelle.core.library.model.VolumeGroup
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.source.komga.comics.KomgaPageFormats
import app.tfdn.lirelle.source.komga.comics.pageAddress
import app.tfdn.lirelle.source.komga.library.filesUnavailable
import app.tfdn.lirelle.source.komga.library.isEpub
import app.tfdn.lirelle.source.komga.library.matchesGroup
import app.tfdn.lirelle.source.komga.library.titleOf
import app.tfdn.lirelle.source.komga.network.KomgaApis
import app.tfdn.lirelle.source.komga.network.KomgaCall
import app.tfdn.lirelle.source.komga.network.KomgaErrors
import app.tfdn.lirelle.source.komga.network.bookFileUrl
import app.tfdn.lirelle.source.komga.network.dto.BookDto
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

private const val Percent = 100.0
private const val Conflict = 409
private const val Absent = 404

/** What this installation's devices are called on Komga, before the profile's id: `lirelle-3f2a9c1d`. */
private const val DevicePrefix = "lirelle-"

/** The format of a page whose format Komga did not say. */
private const val DefaultPageType = "image/jpeg"

/** The format of an EPUB resource whose format Komga did not say. */
private const val DefaultEpubType = "application/xhtml+xml"

private val NotFound = ApiResult.Failure(ApiError.NotFound)

/**
 * A Komga profile's reading of its comics, PDFs and EPUBs (a Komga book is one file, whose id is the book's).
 *
 * The place is the book's read progress: its page for a comic or a PDF, or its Readium progression for an EPUB, and
 * when it was read — the time Komga compares a place written later with. A place is written as a Readium progression
 * of this device (its id, its name), timed when the place was reached; Komga sets it aside (409) when it holds one
 * read later. A place sent late is then [SaveOutcome.Superseded]; the place the user is at right now is sent again
 * just after Komga's, once, as the reading contract asks of a live place (and fails, for the outbox to try again,
 * when Komga cannot say what it holds). A place Komga holds from this very device at the same spot is one sent
 * before whose answer was lost, or which Komga dated otherwise: it is saved. The end of a comic or PDF is sent as
 * its last page, and the end of an EPUB as its last Readium position, which Komga takes as the book read. A place of
 * a book whose media is not ready fails for the outbox to try again later; one of a book gone is not found.
 *
 * Whole files (EPUBs and PDFs) are fetched from `GET api/v1/books/:id/file` on a client with long-transfer patience.
 * No narration, reading session, finished reading nor rating (Komga's capabilities).
 *
 * @param pageFormats the formats of a comic's or PDF's pages, kept by the page source: their number is the book's.
 * @param files the whole-file API, on the profile's client for long transfers.
 * @param now when the device says it is, for the place the user is at right now.
 */
internal class KomgaReader(
    session: ProfileSession,
    api: KomgaApis<KomgaReadingApi>,
    private val errors: KomgaErrors,
    private val pageFormats: KomgaPageFormats,
    private val files: KomgaApis<KomgaFileApi>,
    deviceLabel: DeviceLabelProvider,
    now: () -> Instant = Instant::now,
) : ReaderRepository {

    private val server = KomgaReadingServer(session, api, pageFormats)
    private val progressions = KomgaProgressions(server, DevicePrefix + session.profileId, deviceLabel, now)

    override suspend fun position(fileId: FileId): ApiResult<ReadingPosition> = errors.call(KomgaCall.Content) {
        val book = server.api().book(fileId.value)
        if (isEpub(book)) epubPositionOf(fileId, book, progressions) else pagedPositionOf(fileId, book)
    }

    override suspend fun savePosition(
        fileId: FileId,
        cfi: String?,
        percent: Double,
        editedAt: Instant?,
        page: Int?,
    ): ApiResult<SavedPosition> = errors.call(KomgaCall.Content) {
        val place = if (page != null) {
            val formats = server.formatsOf(fileId)
            // The end, even shown as a last spread of two whose first page the reader gives, is the last page:
            // Komga then marks the book read. Komga refuses a page outside the book.
            val number = if (percent >= Percent) formats.size else page.coerceIn(1, formats.size)
            KomgaPlace.Page(fileId, number, formats)
        } else {
            val positions = server.positionsOf(fileId)
            KomgaPlace.Epub(fileId, positionForPercent(positions, percent))
        }
        progressions.save(place, editedAt)
    }

    override suspend fun saveNarration(
        fileId: FileId,
        place: NarrationPlace,
        percent: Double,
        editedAt: Instant?,
    ): ApiResult<SavedPosition> = NotFound

    override suspend fun saveSession(fileId: FileId, session: ReadingSessionReport): ApiResult<Unit> = NotFound

    override suspend fun finishedReading(bookId: BookId): ApiResult<FinishedReading?> = ApiResult.Success(null)

    override suspend fun rate(readingId: ReadId, rating: Float?): ApiResult<Unit> = NotFound

    /** The series' next book on Komga matching [group]; none after the last or when the next book is another kind. */
    override suspend fun nextVolume(seriesId: SeriesId, bookId: BookId, group: VolumeGroup): ApiResult<NextVolume?> =
        errors.call(KomgaCall.Content) {
            val answer = server.api().next(bookId.value)
            when {
                answer.code() == Absent -> null
                !answer.isSuccessful -> throw HttpException(answer)
                else -> answer.body()?.takeIf { matchesGroup(it, group) }?.let(::nextVolumeOf)
            }
        }

    override fun fileUrl(fileId: FileId, audioless: Boolean): String = bookFileUrl(server.url, fileId)

    override suspend fun download(
        fileId: FileId,
        audioless: Boolean,
        sink: OutputStream,
        onProgress: (DownloadProgress) -> Unit,
    ): ApiResult<Unit> = errors.call(KomgaCall.Content) {
        KomgaFileDownload.fetch(files.forServer(server.url), fileId.value, sink, onProgress)
    }
}

/** The profile's own server, read at each call, with its cached EPUB positions and page formats. */
private class KomgaReadingServer(
    private val session: ProfileSession,
    private val api: KomgaApis<KomgaReadingApi>,
    private val pageFormats: KomgaPageFormats,
) {
    private val epubPositions = ConcurrentHashMap<FileId, List<PositionLocatorDto>>()

    val url: String get() = session.session.value.serverUrl

    fun api(): KomgaReadingApi = api.forServer(url)

    /**
     * The formats of a comic's or PDF's pages. When Komga lists none (`/pages` answers 404 while the book's media is
     * not ready), the book says why: one whose file Komga analyses again, or could not analyse, is still there and
     * its place is worth sending once Komga serves it again, possibly days later — it fails as a server that cannot
     * take it for now ([ApiError.ServerFailed]), which the outbox tries again for as long as it takes. A book gone
     * (404), or ready with no page, is not found, and its place is given up.
     */
    suspend fun formatsOf(fileId: FileId): List<String> {
        val formats = try {
            pageFormats.formats(fileId)
        } catch (refused: HttpException) {
            if (refused.code() != Absent) throw refused
            emptyList()
        }
        if (formats.isNotEmpty()) return formats
        throw unavailableOrMissing(fileId)
    }

    /** The Readium positions of an EPUB, cached for the profile's life; same unavailable-vs-missing rule as pages. */
    suspend fun positionsOf(fileId: FileId): List<PositionLocatorDto> {
        epubPositions[fileId]?.let { return it }
        val loaded = try {
            api().positions(fileId.value).positions
        } catch (refused: HttpException) {
            if (refused.code() != Absent) throw refused
            emptyList()
        }
        if (loaded.isNotEmpty()) {
            epubPositions[fileId] = loaded
            return loaded
        }
        throw unavailableOrMissing(fileId)
    }

    private suspend fun unavailableOrMissing(fileId: FileId): ApiErrorException {
        val book = api().book(fileId.value)
        return ApiErrorException(if (filesUnavailable(book)) ApiError.ServerFailed else ApiError.NotFound)
    }
}

/** A place written to Komga: either a page of a comic/PDF or a Readium position of an EPUB. */
private sealed class KomgaPlace {
    abstract val fileId: FileId

    /** The page numbered [number] (from 1) of the book of [fileId], whose pages have these [formats]. */
    class Page(override val fileId: FileId, val number: Int, val formats: List<String>) : KomgaPlace()

    /** One of Komga's Readium positions of the EPUB of [fileId]. */
    class Epub(override val fileId: FileId, val locator: PositionLocatorDto) : KomgaPlace()
}

/** What Komga holds of a place: when it was read, on which device, and where. */
private class StoredPlace(
    val at: Instant,
    val deviceId: String?,
    val page: Int?,
    val href: String?,
    val progression: Double?,
)

/** The progressions this device writes to Komga. */
private class KomgaProgressions(
    private val server: KomgaReadingServer,
    private val deviceId: String,
    private val deviceLabel: DeviceLabelProvider,
    private val now: () -> Instant,
) {

    /** The place, timed when it was reached ([editedAt]), or now for the place the user is at. */
    suspend fun save(place: KomgaPlace, editedAt: Instant?): SavedPosition =
        write(place, millis(editedAt ?: now()), live = editedAt == null)

    /** The raw stored progression for [fileId]; null when absent (204) or unreadable. */
    suspend fun readOrNull(fileId: FileId): StoredProgressionDto? = try {
        val answer = server.api().progression(fileId.value)
        if (answer.isSuccessful) answer.body() else null
    } catch (_: IOException) {
        null
    } catch (_: HttpException) {
        null
    } catch (_: SerializationException) {
        null
    }

    /**
     * Sends the place; when Komga sets it aside, what it holds decides. A [live] place must not be lost: when Komga
     * cannot say what it holds, the save fails, for the outbox to try again. A late one is simply set aside.
     */
    private suspend fun write(place: KomgaPlace, modified: Instant, live: Boolean): SavedPosition {
        val answer = server.api().saveProgression(place.fileId.value, progression(place, modified))
        if (answer.isSuccessful) return SavedPosition(SaveOutcome.Saved, modified)
        if (answer.code() != Conflict) throw HttpException(answer)
        val stored = if (live) {
            stored(place.fileId) ?: throw ApiErrorException(ApiError.Unexpected)
        } else {
            storedOrNull(place.fileId) ?: return SavedPosition(SaveOutcome.Superseded, storedAt = null)
        }
        return when {
            stored.isOurs(place) -> SavedPosition(SaveOutcome.Saved, stored.at)
            // Once only: a place set aside again is somebody else's, newer still.
            live -> write(place, maxOf(millis(now()), stored.at.plusMillis(1)), live = false)
            else -> SavedPosition(SaveOutcome.Superseded, stored.at)
        }
    }

    /** This very device's place at the same spot: one sent before, whatever time Komga gives it. */
    private fun StoredPlace.isOurs(place: KomgaPlace): Boolean {
        if (deviceId != this@KomgaProgressions.deviceId) return false
        return when (place) {
            is KomgaPlace.Page -> page == place.number
            is KomgaPlace.Epub -> href == place.locator.href &&
                (page == place.locator.locations.position || progression == place.locator.locations.progression)
        }
    }

    /** What Komga holds now; null when it holds nothing, or says it in a way the app cannot read. */
    private suspend fun stored(fileId: FileId): StoredPlace? {
        val answer = server.api().progression(fileId.value)
        if (!answer.isSuccessful) throw HttpException(answer)
        val dto = answer.body() ?: return null
        val at = instantOf(dto.modified) ?: return null
        val loc = dto.locator
        return StoredPlace(at, dto.device?.id, loc?.locations?.position, loc?.href, loc?.locations?.progression)
    }

    /** What Komga holds now; null when it holds nothing, or cannot say. */
    private suspend fun storedOrNull(fileId: FileId): StoredPlace? = try {
        stored(fileId)
    } catch (_: IOException) {
        null
    } catch (_: HttpException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private fun progression(place: KomgaPlace, modified: Instant): ProgressionDto {
        val locator = when (place) {
            is KomgaPlace.Page -> LocatorDto(
                href = pageAddress(server.url, place.fileId, place.number).toString(),
                type = place.formats[place.number - 1].substringBefore(';').trim().ifEmpty { DefaultPageType },
                locations = LocationsDto(
                    fragments = emptyList(),
                    position = place.number,
                    totalProgression = place.number.toDouble() / place.formats.size,
                ),
            )
            is KomgaPlace.Epub -> LocatorDto(
                href = place.locator.href,
                type = place.locator.type.substringBefore(';').trim().ifEmpty { DefaultEpubType },
                locations = LocationsDto(
                    fragments = emptyList(),
                    position = place.locator.locations.position,
                    progression = place.locator.locations.progression ?: 0.0,
                    totalProgression = place.locator.locations.totalProgression ?: 0.0,
                ),
            )
        }
        return ProgressionDto(
            modified = modified.toString(),
            device = DeviceDto(deviceId, deviceLabel.label()),
            locator = locator,
        )
    }
}

/**
 * The Readium position of [positions] closest to [percent] (0..100): the last one at 100 % (which Komga takes as
 * finished), the first one at 0 %, otherwise the closest non-terminal position whose `totalProgression` is nearest
 * `percent / 100` so an unfinished save never marks the book finished.
 */
private fun positionForPercent(positions: List<PositionLocatorDto>, percent: Double): PositionLocatorDto = when {
    percent >= Percent -> positions.last()
    percent <= 0.0 -> positions.first()
    else -> {
        val target = (percent / Percent).coerceIn(0.0, 1.0)
        val candidates = if (positions.size > 1) positions.dropLast(1) else positions
        candidates.minBy { abs((it.locations.totalProgression ?: 0.0) - target) }
    }
}

/** Komga is sent no finer time than the millisecond. */
private fun millis(at: Instant): Instant = at.truncatedTo(ChronoUnit.MILLIS)

private suspend fun epubPositionOf(
    fileId: FileId,
    dto: BookDto,
    progressions: KomgaProgressions,
): ReadingPosition {
    val progress = dto.readProgress ?: return ReadingPosition(fileId, cfi = null, percent = 0.0, updatedAt = null)
    val bookAt = instantOf(progress.readDate) ?: instantOf(progress.lastModified)
    if (progress.completed) {
        return ReadingPosition(fileId, cfi = null, percent = Percent, updatedAt = bookAt, page = null)
    }
    val stored = progressions.readOrNull(fileId)
    val total = stored?.locator?.locations?.totalProgression
    val percent = if (total != null) {
        (total * Percent).coerceIn(0.0, Percent)
    } else {
        pagePercent(progress.page, dto.media.pagesCount)
    }
    val updatedAt = instantOf(stored?.modified) ?: bookAt
    return ReadingPosition(fileId, cfi = null, percent = percent, updatedAt = updatedAt, page = null)
}

/**
 * The place of a paged book (comic or PDF): none when never opened; the last page of a book marked read, whatever
 * page Komga kept; the time it was read (the time Komga compares a later place with), else when Komga last wrote it.
 */
private fun pagedPositionOf(fileId: FileId, dto: BookDto): ReadingPosition {
    val progress = dto.readProgress ?: return ReadingPosition(fileId, cfi = null, percent = 0.0, updatedAt = null)
    val count = dto.media.pagesCount
    val page = if (progress.completed && count > 0) count else progress.page
    val percent = if (progress.completed) Percent else pagePercent(page, count)
    return ReadingPosition(
        fileId = fileId,
        cfi = null,
        percent = percent,
        updatedAt = instantOf(progress.readDate) ?: instantOf(progress.lastModified),
        page = page.takeIf { it > 0 },
    )
}

private fun pagePercent(page: Int, count: Int): Double =
    if (count <= 0) 0.0 else (page * Percent / count).coerceIn(0.0, Percent)

private fun nextVolumeOf(dto: BookDto) =
    NextVolume(BookId(dto.id), titleOf(dto), dto.metadata.number?.trim()?.takeIf { it.isNotEmpty() })

/** A time Komga sends, in UTC (`Z`) or with its offset; null when absent or unreadable. */
private fun instantOf(text: String?): Instant? = text?.let {
    try {
        OffsetDateTime.parse(it).toInstant()
    } catch (_: DateTimeParseException) {
        null
    }
}
