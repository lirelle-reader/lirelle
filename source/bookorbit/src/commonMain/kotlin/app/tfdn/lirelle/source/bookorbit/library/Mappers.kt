package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.library.model.Author
import app.tfdn.lirelle.core.library.model.AuthorRef
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.BookSummary
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.FileReading
import app.tfdn.lirelle.core.library.model.RawSeriesCounts
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.library.model.RelatedBook
import app.tfdn.lirelle.core.library.model.Series
import app.tfdn.lirelle.core.library.model.SeriesRef
import app.tfdn.lirelle.core.library.model.SeriesUnit
import app.tfdn.lirelle.core.library.model.SeriesUnitCounts
import app.tfdn.lirelle.core.library.model.Shelf
import app.tfdn.lirelle.core.library.model.ShelfKind
import app.tfdn.lirelle.core.library.model.fileToRead
import app.tfdn.lirelle.core.library.model.isAudioFormat
import app.tfdn.lirelle.core.library.model.mediaProfileOf
import app.tfdn.lirelle.core.library.model.normalizeRating
import app.tfdn.lirelle.core.library.model.pagedKindOf
import app.tfdn.lirelle.core.library.model.parseSeriesUnit
import app.tfdn.lirelle.core.library.model.resolveSeriesUnitProgress
import app.tfdn.lirelle.source.bookorbit.library.dto.AuthorSummaryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BookCardDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BookDetailDto
import app.tfdn.lirelle.source.bookorbit.library.dto.BookSeriesMembershipDto
import app.tfdn.lirelle.source.bookorbit.library.dto.CollectionDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ReadStatusDto
import app.tfdn.lirelle.source.bookorbit.library.dto.ReadingProgressListDto
import app.tfdn.lirelle.source.bookorbit.library.dto.RelatedBookDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SeriesInfoDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SeriesSummaryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SessionStatsDto
import app.tfdn.lirelle.source.bookorbit.library.dto.SmartScopeDto
import app.tfdn.lirelle.source.bookorbit.network.authorIdOf
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.fileIdOf
import app.tfdn.lirelle.source.bookorbit.network.toModel
import app.tfdn.lirelle.source.bookorbit.network.seriesIdOf
import app.tfdn.lirelle.source.bookorbit.network.shelfIdOf
import io.ktor.http.encodeURLParameter
import kotlin.math.roundToInt
import kotlin.time.Instant

private const val SeriesTileCovers = 3
private const val FullPercent = 100
private const val Thumbnail = "thumbnail"
private const val Cover = "cover"

/**
 * Turns wire models into models. Cover and portrait URLs are made absolute here, against
 * the session's server, so the UI never builds a URL.
 */
internal class LibraryMapper(private val serverUrl: String) {
    private val audioCovers = AudioCovers(serverUrl)

    fun summary(dto: BookCardDto) = BookSummary(
        id = bookIdOf(dto.id),
        title = dto.title.orEmpty(),
        authors = dto.authors,
        series = seriesRef(dto.seriesId, dto.seriesName, dto.seriesIndex, dto.seriesUnit, dto.seriesVolumeIndex),
        coverUrl = if (dto.hasCover) imageUrl(dto.id, Thumbnail, dto.coverVersion) else null,
        coverShape = shapeOf(dto.coverAspectRatio),
        media = mediaProfileOf(dto.files.map(::mediaFile)),
        readState = readStateOf(dto.readStatus),
        progressPercent = dto.readingProgress?.let(::percent),
        lastActivityAt = instant(dto.readStatus?.updatedAt),
        hasAudioFiles = dto.files.any { isContentRole(it.role) && isAudioFormat(it.format) },
        pagedKind = pagedKindOf(
            fileToRead(dto.files.filter { isContentRole(it.role) }, { it.format }, { isPrimaryRole(it.role) })?.format,
        ),
    )

    fun related(dto: RelatedBookDto): RelatedBook {
        val unit = parseSeriesUnit(dto.seriesUnit)
        return RelatedBook(
            id = bookIdOf(dto.id),
            title = dto.title.orEmpty(),
            authors = dto.authors,
            coverUrl = if (dto.hasCover) imageUrl(dto.id, Thumbnail, dto.coverVersion) else null,
            coverShape = shapeOf(dto.coverAspectRatio),
            seriesIndex = dto.seriesIndex,
            readState = readStateOf(dto.readStatus),
            seriesUnit = unit,
            seriesVolumeIndex = runOf(unit, dto.seriesVolumeIndex),
        )
    }

    fun series(dto: SeriesSummaryDto): Series {
        val counts = dto.unitCounts?.let {
            SeriesUnitCounts(it.volume.coerceAtLeast(0), it.chapter.coerceAtLeast(0), it.issue.coerceAtLeast(0))
        }
        val progress = resolveSeriesUnitProgress(
            RawSeriesCounts(
                ownedVolumeCount = dto.ownedVolumeCount,
                readVolumeCount = dto.readVolumeCount,
                bookCount = dto.bookCount,
                readCount = dto.readCount,
                unitCounts = counts,
                chapterReadCount = dto.chapterReadCount,
            ),
        )
        return Series(
            id = seriesIdOf(dto.id),
            name = dto.name,
            authors = dto.authors,
            bookCount = progress.ownedTotal,
            readCount = progress.readTotal,
            coverUrls = dto.coverBookIds.take(SeriesTileCovers).map { imageUrl(it, Thumbnail, version = null) },
            lastAddedAt = instant(dto.lastAddedAt),
            unitCounts = counts,
            ownedVolumes = progress.ownedVolumes,
            readVolumes = progress.readVolumes,
            ownedChapters = progress.ownedChapters,
            readChapters = progress.readChapters,
        )
    }

    fun series(dto: SeriesInfoDto, coverUrls: List<String>): Series {
        val counts = dto.unitCounts?.let {
            SeriesUnitCounts(it.volume.coerceAtLeast(0), it.chapter.coerceAtLeast(0), it.issue.coerceAtLeast(0))
        }
        val progress = resolveSeriesUnitProgress(
            RawSeriesCounts(
                ownedVolumeCount = dto.ownedVolumeCount,
                readVolumeCount = dto.readVolumeCount,
                bookCount = dto.bookCount,
                readCount = dto.readCount,
                unitCounts = counts,
                chapterReadCount = dto.chapterReadCount,
            ),
        )
        return Series(
            id = seriesIdOf(dto.id),
            name = dto.name,
            authors = dto.authors,
            bookCount = progress.ownedTotal,
            readCount = progress.readTotal,
            coverUrls = coverUrls,
            lastAddedAt = null,
            unitCounts = counts,
            ownedVolumes = progress.ownedVolumes,
            readVolumes = progress.readVolumes,
            ownedChapters = progress.ownedChapters,
            readChapters = progress.readChapters,
        )
    }

    fun author(dto: AuthorSummaryDto) = Author(
        id = authorIdOf(dto.id),
        name = dto.name,
        bookCount = dto.workCount ?: dto.bookCount,
        portraitUrl = dto.imageUrl?.let { if (it.startsWith("/")) serverUrl + it else it },
    )

    fun collection(dto: CollectionDto) = Shelf(ShelfKind.Collection, shelfIdOf(dto.id), dto.name, dto.bookCount)

    fun smartList(dto: SmartScopeDto) = Shelf(ShelfKind.SmartList, shelfIdOf(dto.id), dto.name, dto.bookCount)

    /** [audioChapterCount] comes from the book's audio metadata and is shown on audio files. */
    @Suppress("LongParameterList")
    fun detail(
        dto: BookDetailDto,
        audioChapterCount: Int?,
        groupsEditions: Boolean = false,
        canRateBook: Boolean = false,
        halfStarRatings: Boolean = false,
        cawpileEnabled: Boolean = false,
        cawpileHalfStars: Boolean = false,
    ) = BookDetail(
        id = bookIdOf(dto.id),
        title = dto.title.orEmpty(),
        subtitle = dto.subtitle,
        authors = dto.authors.map { AuthorRef(authorIdOf(it.id), it.name) },
        series = primarySeriesRef(dto),
        coverUrl = if (dto.coverMedia.isNotEmpty()) imageUrl(dto.id, Cover, dto.coverVersion) else null,
        coverShape = shapeOf(dto.coverAspectRatio),
        media = mediaProfileOf(dto.files.map(::mediaFile)),
        description = dto.description?.takeIf { it.isNotBlank() },
        // A genre is a link to its books: one without a name would lead nowhere.
        genres = dto.genres.filter { it.isNotBlank() },
        rating = normalizeRating(dto.ratingExact ?: dto.rating),
        pageCount = dto.pageCount,
        publishedYear = dto.publishedYear,
        publisher = dto.publisher,
        language = dto.language,
        isbn = dto.isbn13 ?: dto.isbn10,
        libraryName = dto.libraryName,
        addedAt = instant(dto.addedAt),
        narrators = dto.audioMetadata?.narrators.orEmpty().map { it.name },
        collections = dto.collections.map { it.name },
        files = dto.files.filter { isContentRole(it.role) }.map { bookFile(it, audioChapterCount) },
        readState = readStateOf(dto.readStatus),
        startedAt = instant(dto.readStatus?.startedAt),
        audioCover = dto.covers?.audio?.let { audioCovers.of(dto.id, it.updatedAt) },
        editionName = dto.editionName?.trim()?.takeIf { it.isNotEmpty() },
        editions = editionsOf(dto, groupsEditions) { number, version -> imageUrl(number, Thumbnail, version) },
        canRate = canRateBook && "rating" !in dto.lockedFields,
        halfStarRatings = halfStarRatings,
        cawpile = dto.cawpile?.toModel(),
        cawpileEnabled = cawpileEnabled,
        cawpileHalfStars = cawpileHalfStars,
    ).withReaderFileWithoutDownload()

    /**
     * The server lists every file of the book, those never opened included: they carry a
     * percentage of 0 and no date. Only a dated item is reading, and the latest one counts.
     */
    fun reading(progress: ReadingProgressListDto, stats: SessionStatsDto): BookReading {
        val dated = progress.items
            .mapNotNull { item -> instant(item.updatedAt)?.let { it to item } }
        val latest = dated.maxByOrNull { it.first }
        val perFile = dated.associate { (updatedAt, item) ->
            val fileId = fileIdOf(item.fileId)
            fileId to FileReading(
                fileId = fileId,
                progressPercent = item.percentage?.let(::percent),
                page = item.text?.page,
                positionAt = updatedAt,
            )
        }
        return BookReading(
            progressPercent = latest?.second?.percentage?.let(::percent),
            lastReadAt = listOfNotNull(latest?.first, instant(stats.lastSessionAt)).maxOrNull(),
            totalSeconds = stats.totalSeconds,
            sessionCount = stats.totalSessions,
            page = latest?.second?.text?.page,
            positionAt = latest?.first,
            files = perFile,
        )
    }

    /** The version is part of the URL, so a changed cover is a new cache entry. */
    private fun imageUrl(bookNumber: Long, image: String, version: String?): String =
        "$serverUrl/api/v1/books/$bookNumber/$image" + versionQuery(version)
}

private fun seriesRef(
    id: Long?,
    name: String?,
    index: String?,
    rawUnit: String? = null,
    rawVolumeIndex: String? = null,
): SeriesRef? = name?.takeIf { it.isNotBlank() }?.let {
    val unit = parseSeriesUnit(rawUnit)
    SeriesRef(id?.let(::seriesIdOf), it, index, unit = unit, volumeIndex = runOf(unit, rawVolumeIndex))
}

/**
 * `BookDetailDto` carries `unit` and `volumeIndex` on `seriesMemberships` rather than top-level fields in
 * BookOrbit 3.11.0. Match `seriesId` first, then fall back to the lowest `displayOrder` membership.
 */
private fun primarySeriesRef(dto: BookDetailDto): SeriesRef? {
    val primary: BookSeriesMembershipDto? =
        dto.seriesMemberships.firstOrNull { dto.seriesId != null && it.seriesId == dto.seriesId }
            ?: dto.seriesMemberships.minByOrNull { it.displayOrder }
    val rawUnit = dto.seriesUnit ?: primary?.unit
    val rawVolumeIndex = dto.seriesVolumeIndex ?: primary?.volumeIndex
    return seriesRef(dto.seriesId, dto.seriesName, dto.seriesIndex, rawUnit, rawVolumeIndex)
}

private fun runOf(unit: SeriesUnit?, rawVolumeIndex: String?): String? =
    if (unit == SeriesUnit.Chapter || unit == SeriesUnit.Issue) {
        rawVolumeIndex?.trim()?.takeIf { it.isNotEmpty() }
    } else {
        null
    }

private fun shapeOf(ratio: String) = if (ratio == "1/1") CoverShape.Square else CoverShape.Portrait

private fun readStateOf(dto: ReadStatusDto?): ReadState? = when (dto?.status) {
    "unread" -> ReadState.Unread
    "want_to_read" -> ReadState.WantToRead
    "reading", "rereading", "on_hold" -> ReadState.Reading
    "read", "skimmed" -> ReadState.Read
    "abandoned" -> ReadState.Abandoned
    else -> null
}

private fun percent(value: Double): Int = value.roundToInt().coerceIn(0, FullPercent)

private fun versionQuery(version: String?): String =
    if (version.isNullOrEmpty()) "" else "?t=" + version.encodeURLParameter(spaceToPlus = true)

/**
 * "2017-08-20 10:05:17.785287+00": what the series list sends instead of an ISO instant. The
 * offset is read in the three forms a database writes it: `+05:30`, `+0530` and `+05`.
 */
private val DatabaseTimestamp = Regex(
    """^(?<date>\d{4}-\d{2}-\d{2}) (?<time>\d{2}:\d{2}:\d{2}(?:\.\d+)?)(?<off>[+-]\d{2})(?::?(?<min>\d{2}))?$""",
)

/** A time sent by the server, in either of its two forms; null when absent or unreadable. */
internal fun instant(text: String?): Instant? = text?.let { isoInstant(it) ?: databaseInstant(it) }

private fun isoInstant(text: String): Instant? = try {
    Instant.parse(text)
} catch (_: IllegalArgumentException) {
    null
}

private fun databaseInstant(text: String): Instant? = DatabaseTimestamp.matchEntire(text)?.let { match ->
    val date = match.groups["date"]?.value
    val time = match.groups["time"]?.value
    val offset = match.groups["off"]?.value
    val minutes = match.groups["min"]?.value.orEmpty().ifEmpty { "00" }
    if (date != null && time != null && offset != null) isoInstant("${date}T$time$offset:$minutes") else null
}
