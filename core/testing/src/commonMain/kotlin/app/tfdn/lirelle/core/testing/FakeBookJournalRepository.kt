package app.tfdn.lirelle.core.testing

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import app.tfdn.lirelle.core.library.model.BookJournalStatus
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlin.time.Clock
import kotlin.time.Instant

/** In-memory [BookJournalRepository] for unit and Compose UI tests. */
class FakeBookJournalRepository(
    var supported: Boolean = true,
    initial: List<BookJournalEntry> = emptyList(),
) : BookJournalRepository {

    private val entries = initial.toMutableList()
    var nextError: ApiError? = null
    var listCalls: Int = 0

    override suspend fun supportsJournal(): Boolean = supported

    override suspend fun list(bookId: BookId, status: BookJournalStatus): ApiResult<List<BookJournalEntry>> {
        listCalls++
        nextError?.let { return ApiResult.Failure(it) }
        val filtered = entries
            .filter {
                it.bookId == bookId &&
                    (status == BookJournalStatus.Active && it.deletedAt == null ||
                        status == BookJournalStatus.Trashed && it.deletedAt != null)
            }
            .sortedByDescending { it.createdAt }
        return ApiResult.Success(filtered)
    }

    override suspend fun create(
        bookId: BookId,
        clientId: String,
        draft: BookJournalDraft,
        createdAt: Instant,
    ): ApiResult<BookJournalEntry> {
        nextError?.let { return ApiResult.Failure(it) }
        entries.firstOrNull { it.clientId == clientId }?.let { return ApiResult.Success(it) }
        val entry = BookJournalEntry(
            clientId = clientId,
            bookId = bookId,
            body = draft.body.trim(),
            quote = draft.quote?.trim()?.takeIf { it.isNotEmpty() },
            chapterTitle = draft.chapterTitle,
            positionPercent = draft.positionPercent,
            cfi = draft.cfi,
            positionSeconds = draft.positionSeconds,
            createdAt = createdAt,
            updatedAt = createdAt,
        )
        entries.add(0, entry)
        return ApiResult.Success(entry)
    }

    override suspend fun update(
        bookId: BookId,
        clientId: String,
        body: String,
        quote: String?,
    ): ApiResult<BookJournalEntry> {
        nextError?.let { return ApiResult.Failure(it) }
        val idx = entries.indexOfFirst { it.bookId == bookId && it.clientId == clientId && it.deletedAt == null }
        if (idx < 0) return ApiResult.Failure(ApiError.NotFound)
        val updated = entries[idx].copy(
            body = body.trim(),
            quote = quote?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = Clock.System.now(),
        )
        entries[idx] = updated
        return ApiResult.Success(updated)
    }

    override suspend fun trash(bookId: BookId, clientId: String): ApiResult<Unit> {
        nextError?.let { return ApiResult.Failure(it) }
        val idx = entries.indexOfFirst { it.bookId == bookId && it.clientId == clientId }
        if (idx < 0) return ApiResult.Failure(ApiError.NotFound)
        if (entries[idx].deletedAt == null) {
            entries[idx] = entries[idx].copy(deletedAt = Clock.System.now())
        }
        return ApiResult.Success(Unit)
    }

    override suspend fun restore(bookId: BookId, clientId: String): ApiResult<BookJournalEntry> {
        nextError?.let { return ApiResult.Failure(it) }
        val idx = entries.indexOfFirst { it.bookId == bookId && it.clientId == clientId && it.deletedAt != null }
        if (idx < 0) return ApiResult.Failure(ApiError.NotFound)
        val restored = entries[idx].copy(deletedAt = null, updatedAt = Clock.System.now())
        entries[idx] = restored
        return ApiResult.Success(restored)
    }

    override suspend fun purge(bookId: BookId, clientId: String): ApiResult<Unit> {
        nextError?.let { return ApiResult.Failure(it) }
        val removed = entries.removeAll { it.bookId == bookId && it.clientId == clientId && it.deletedAt != null }
        return if (removed) ApiResult.Success(Unit) else ApiResult.Failure(ApiError.NotFound)
    }
}
