package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.model.BookJournalDraft
import app.tfdn.lirelle.core.library.model.BookJournalEntry
import app.tfdn.lirelle.core.library.model.BookJournalStatus
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.library.dto.BookJournalEntryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.CreateBookJournalEntryRequest
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.bookOrbit
import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

internal class DefaultBookJournalRepository(
    private val api: ApiProvider<BookJournalApi>,
    private val errors: ErrorMapper,
    private val features: ServerFeatures,
    private val serverUrl: () -> String?,
) : BookJournalRepository {

    override suspend fun supportsJournal(): Boolean = features.supportsAttestedRoutes()

    override suspend fun list(bookId: BookId, status: BookJournalStatus): ApiResult<List<BookJournalEntry>> =
        call { remote ->
            val wireStatus = when (status) {
                BookJournalStatus.Active -> "active"
                BookJournalStatus.Trashed -> "trashed"
            }
            remote.list(bookId.bookOrbit(), wireStatus).map(::toEntry)
        }

    override suspend fun create(
        bookId: BookId,
        clientId: String,
        draft: BookJournalDraft,
        createdAt: Instant,
    ): ApiResult<BookJournalEntry> = call { remote ->
        val body = CreateBookJournalEntryRequest(
            clientId = clientId,
            body = draft.body.trim(),
            quote = draft.quote?.trim()?.takeIf { it.isNotEmpty() },
            chapterTitle = draft.chapterTitle?.trim()?.takeIf { it.isNotEmpty() },
            positionPercent = draft.positionPercent,
            cfi = draft.cfi?.trim()?.takeIf { it.isNotEmpty() },
            positionSeconds = draft.positionSeconds,
            createdAt = createdAt.toString(),
        )
        toEntry(remote.create(bookId.bookOrbit(), body))
    }

    override suspend fun update(
        bookId: BookId,
        clientId: String,
        body: String,
        quote: String?,
    ): ApiResult<BookJournalEntry> = call { remote ->
        val cleanedQuote = quote?.trim()?.takeIf { it.isNotEmpty() }
        val request = buildJsonObject {
            put("body", JsonPrimitive(body.trim()))
            put("quote", cleanedQuote?.let(::JsonPrimitive) ?: JsonNull)
        }
        toEntry(remote.update(bookId.bookOrbit(), clientId, request))
    }

    override suspend fun trash(bookId: BookId, clientId: String): ApiResult<Unit> = call { remote ->
        remote.trash(bookId.bookOrbit(), clientId)
    }

    override suspend fun restore(bookId: BookId, clientId: String): ApiResult<BookJournalEntry> = call { remote ->
        toEntry(remote.restore(bookId.bookOrbit(), clientId))
    }

    override suspend fun purge(bookId: BookId, clientId: String): ApiResult<Unit> = call { remote ->
        remote.purge(bookId.bookOrbit(), clientId)
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> call(block: suspend (BookJournalApi) -> T): ApiResult<T> {
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        if (!features.supportsAttestedRoutes()) return ApiResult.Failure(ApiError.Unexpected)
        return errors.call(CallKind.Authenticated) {
            try {
                block(remote)
            } catch (throwable: Exception) {
                if (errors.isAttestationRefused(throwable)) {
                    features.markAttestedRoutesLocked()
                }
                throw throwable
            }
        }
    }

    private fun toEntry(dto: BookJournalEntryDto): BookJournalEntry = BookJournalEntry(
        clientId = dto.clientId,
        bookId = bookIdOf(dto.bookId),
        body = dto.body,
        quote = dto.quote,
        chapterTitle = dto.chapterTitle,
        positionPercent = dto.positionPercent,
        cfi = dto.cfi,
        positionSeconds = dto.positionSeconds,
        createdAt = parseInstant(dto.createdAt),
        updatedAt = parseInstant(dto.updatedAt),
        deletedAt = dto.deletedAt?.let(::parseInstant),
    )

    private fun parseInstant(raw: String): Instant = try {
        Instant.parse(raw)
    } catch (_: DateTimeParseException) {
        Instant.EPOCH
    }
}
