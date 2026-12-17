package app.tfdn.lirelle.core.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import app.tfdn.lirelle.core.library.model.BookJournalStatus
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlin.time.Clock
import kotlin.time.Instant

/** Per-book reading journal backed by the profile's server, when the server supports it. */
interface BookJournalRepository {
    /** Whether the connected server currently supports per-book reading journal routes. */
    suspend fun supportsJournal(): Boolean = false

    suspend fun list(
        bookId: BookId,
        status: BookJournalStatus = BookJournalStatus.Active,
    ): ApiResult<List<BookJournalEntry>>

    suspend fun create(
        bookId: BookId,
        clientId: String,
        draft: BookJournalDraft,
        createdAt: Instant = Clock.System.now(),
    ): ApiResult<BookJournalEntry>

    /** Updates [body] and [quote] (passing `null` clears the quote) while preserving captured position fields. */
    suspend fun update(
        bookId: BookId,
        clientId: String,
        body: String,
        quote: String?,
    ): ApiResult<BookJournalEntry>

    suspend fun trash(bookId: BookId, clientId: String): ApiResult<Unit>

    suspend fun restore(bookId: BookId, clientId: String): ApiResult<BookJournalEntry>

    suspend fun purge(bookId: BookId, clientId: String): ApiResult<Unit>

    companion object {
        const val BodyMaxLength = 10_000
        const val QuoteMaxLength = 5_000
    }
}

/** Default repository for sources without a reading journal API. */
object NoOpBookJournalRepository : BookJournalRepository {
    override suspend fun supportsJournal(): Boolean = false

    override suspend fun list(bookId: BookId, status: BookJournalStatus): ApiResult<List<BookJournalEntry>> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun create(
        bookId: BookId,
        clientId: String,
        draft: BookJournalDraft,
        createdAt: Instant,
    ): ApiResult<BookJournalEntry> = ApiResult.Failure(ApiError.NotFound)

    override suspend fun update(
        bookId: BookId,
        clientId: String,
        body: String,
        quote: String?,
    ): ApiResult<BookJournalEntry> = ApiResult.Failure(ApiError.NotFound)

    override suspend fun trash(bookId: BookId, clientId: String): ApiResult<Unit> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun restore(bookId: BookId, clientId: String): ApiResult<BookJournalEntry> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun purge(bookId: BookId, clientId: String): ApiResult<Unit> =
        ApiResult.Failure(ApiError.NotFound)
}
