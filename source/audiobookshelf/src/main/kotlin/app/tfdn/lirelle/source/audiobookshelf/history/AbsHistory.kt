package app.tfdn.lirelle.source.audiobookshelf.history

import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.history.model.HistoryCapabilities
import app.tfdn.lirelle.core.history.model.HistoryPeriod
import app.tfdn.lirelle.core.history.model.RatingResult
import app.tfdn.lirelle.core.history.model.ReadMarks
import app.tfdn.lirelle.core.history.model.ReadOutcome
import app.tfdn.lirelle.core.history.model.ReadPage
import app.tfdn.lirelle.core.history.model.ReadRecord
import app.tfdn.lirelle.core.history.model.ReadingSummary
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProfileServer
import app.tfdn.lirelle.source.audiobookshelf.library.AbsRemote
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsItemIdsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsListeningStatsDto
import java.time.ZoneId

/** How many items one request of the History asks for. */
private const val ItemBatch = 50

/**
 * An Audiobookshelf profile's History: the books the account finished, one row each, newest finish first, built
 * from the account's records and its listening statistics. The server keeps one record per item and forgets a
 * finish once the book is listened to again (spec §6, said in the README with #71), so the History is the books
 * finished now, each once. Durations are listening time only: reading an ebook leaves no trace on the server. There
 * is no outcome, rating, marks, pages, sessions nor rereads.
 *
 * The server pages nothing here, so the first page of a period (offset 0: coming back to History, another year, a
 * retry) reads everything again and the next pages take the rows already read, as Kavita's History does. The rows
 * of each page go to [cache] for their detail.
 *
 * @param zone the device's calendar, which the days of a finish are told in.
 */
internal class AbsHistory(
    private val server: AbsProfileServer,
    private val cache: ReadRecordCache,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : HistoryRepository {

    override val capabilities = HistoryCapabilities(
        summary = true,
        outcomes = false,
        rating = false,
        marks = false,
        durations = true,
        sessions = false,
        rereads = false,
        pages = false,
    )

    /** The last load: every finished book and the statistics, all years, and the period it was made for. */
    @Volatile
    private var loaded: Load? = null

    /**
     * A page of the books finished in [period], from [offset]. Only finished reads exist: asked for none, nothing
     * is asked. No month totals: the screen counts the reads of each month from its rows.
     */
    override suspend fun log(
        period: HistoryPeriod,
        outcomes: Set<ReadOutcome>,
        newestFirst: Boolean,
        offset: Int,
        limit: Int,
    ): ApiResult<ReadPage> {
        if (ReadOutcome.Completed !in outcomes) {
            return ApiResult.Success(ReadPage(emptyList(), months = null, total = 0, offset, limit))
        }
        return server.call { remote ->
            val held = loaded?.takeIf { offset > 0 && it.period == period }
            val load = held ?: load(remote, period).also { loaded = it }
            val reads = load.rows.filter { period.year == null || it.endedOn?.year == period.year }
            val ordered = if (newestFirst) reads else reads.asReversed()
            val records = ordered.drop(offset).take(limit.coerceAtLeast(0))
            cache.put(records)
            ReadPage(records, months = null, total = ordered.size, offset = offset, limit = limit)
        }
    }

    override suspend fun summary(period: HistoryPeriod): ApiResult<ReadingSummary> = server.call { remote ->
        val load = load(remote, period)
        AbsFinished(server.serverUrl(), zone()).summary(load.rows, load.stats, period)
    }

    /** The finished books of the account with their items, by batches, and the statistics. */
    private suspend fun load(remote: AbsRemote, period: HistoryPeriod): Load {
        val finished = remote.api.me().mediaProgress.finishedBooks()
        val stats = remote.api.listeningStats()
        val items = finished.map { it.libraryItemId }.chunked(ItemBatch)
            .flatMap { remote.api.items(AbsItemIdsDto(it)).libraryItems }
            .associateBy { it.id }
        val rows = AbsFinished(server.serverUrl(), zone()).rows(finished, items, stats)
        return Load(period, rows, stats)
    }

    /** A book's finish is on no mark of its own. */
    override suspend fun marks(readId: ReadId): ApiResult<ReadMarks> = ApiResult.Failure(ApiError.NotFound)

    /** A finished book cannot be rated here: the server rates nothing. */
    override suspend fun setRating(readId: ReadId, stars: Int?): ApiResult<RatingResult> =
        ApiResult.Failure(ApiError.NotFound)
}

/** The rows of every finished book, newest finish first, with the statistics, as loaded for [period]. */
private class Load(val period: HistoryPeriod, val rows: List<ReadRecord>, val stats: AbsListeningStatsDto)
