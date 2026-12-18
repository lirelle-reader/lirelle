package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.model.NotebookBookLabel
import app.tfdn.lirelle.core.library.model.NotebookBookRow
import app.tfdn.lirelle.core.library.model.NotebookBooksPage
import app.tfdn.lirelle.core.library.model.NotebookColorCount
import app.tfdn.lirelle.core.library.model.NotebookEntriesPage
import app.tfdn.lirelle.core.library.model.NotebookEntry
import app.tfdn.lirelle.core.library.model.NotebookFilter
import app.tfdn.lirelle.core.library.model.NotebookOnThisDay
import app.tfdn.lirelle.core.library.model.NotebookOnThisDayYear
import app.tfdn.lirelle.core.library.model.NotebookOriginCount
import app.tfdn.lirelle.core.library.model.NotebookOverview
import app.tfdn.lirelle.core.library.model.NotebookReviewDeck
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.bookorbit.library.dto.AnnotationColorNamesDto
import app.tfdn.lirelle.source.bookorbit.library.dto.AnnotationColorNamesPayloadDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookBookLabelDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookBooksResponseDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookEntriesResponseDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookEntryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookOnThisDayResponseDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookOverviewDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookReviewResponseDto
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.BookOrbitHttpException
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bodyOrThrow
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import app.tfdn.lirelle.source.bookorbit.network.bookOrbit
import app.tfdn.lirelle.source.bookorbit.network.readErrorBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlin.concurrent.Volatile
import kotlin.time.Instant

private const val HttpNotFound = 404
private const val DefaultHighlightHex = "#FACC15"

@Suppress("TooManyFunctions")
internal class DefaultNotebookRepository(
    private val api: ApiProvider<NotebookApi>,
    private val errors: ErrorMapper,
    private val features: ServerFeatures,
    private val serverUrl: () -> String?,
) : NotebookRepository {

    @Volatile
    private var notebookRouteMissing: Boolean = false

    @Volatile
    private var colorsRouteMissing: Boolean = false

    override val supported: Boolean
        get() = !notebookRouteMissing && serverUrl() != null

    override suspend fun overview(filter: NotebookFilter): ApiResult<NotebookOverview> =
        guardedNotebookCall { remote ->
            val dto = unwrap<NotebookOverviewDto>(
                remote.overview(
                    starred = filter.starredOnly.takeIf { it },
                    colors = filter.colors.takeIf { it.isNotEmpty() }?.joinToString(","),
                    hasNote = filter.hasNoteOnly.takeIf { it },
                    bookId = filter.bookId?.bookOrbit(),
                    q = filter.query.trim().takeIf { it.isNotEmpty() },
                ),
                markMissing = { notebookRouteMissing = true },
            )
            NotebookOverview(
                total = dto.total,
                highlights = dto.highlights,
                journal = dto.journal,
                bookmarks = dto.bookmarks,
                reviews = dto.reviews,
                starred = dto.starred,
                withNotes = dto.withNotes,
                approximate = dto.approximate,
                books = dto.books,
                colors = dto.colors.map { NotebookColorCount(it.color.uppercase(), it.count) },
                origins = dto.origins.map { NotebookOriginCount(it.origin, it.count) },
            )
        }

    override suspend fun entries(
        filter: NotebookFilter,
        cursor: String?,
        limit: Int,
    ): ApiResult<NotebookEntriesPage> = guardedNotebookCall { remote ->
        val dto = unwrap<NotebookEntriesResponseDto>(
            remote.entries(
                kinds = filter.kinds.takeIf { it.isNotEmpty() }?.joinToString(",") { it.apiName },
                starred = filter.starredOnly.takeIf { it },
                colors = filter.colors.takeIf { it.isNotEmpty() }?.joinToString(","),
                hasNote = filter.hasNoteOnly.takeIf { it },
                bookId = filter.bookId?.bookOrbit(),
                q = filter.query.trim().takeIf { it.isNotEmpty() },
                sort = filter.sort.apiName,
                cursor = cursor,
                limit = limit,
            ),
            markMissing = { notebookRouteMissing = true },
        )
        NotebookEntriesPage(
            items = dto.items.mapNotNull { it.toModel() },
            books = dto.books.toBookMap(),
            nextCursor = dto.nextCursor,
        )
    }

    override suspend fun books(
        query: String,
        cursor: String?,
        limit: Int,
    ): ApiResult<NotebookBooksPage> = guardedNotebookCall { remote ->
        val dto = unwrap<NotebookBooksResponseDto>(
            remote.books(
                q = query.trim().takeIf { it.isNotEmpty() },
                cursor = cursor,
                limit = limit,
            ),
            markMissing = { notebookRouteMissing = true },
        )
        NotebookBooksPage(
            items = dto.items.map { row ->
                NotebookBookRow(
                    book = row.book.toModel(),
                    highlights = row.highlights,
                    journal = row.journal,
                    bookmarks = row.bookmarks,
                    hasReview = row.hasReview,
                    colors = row.colors.map { NotebookColorCount(it.color.uppercase(), it.count) },
                    lastActivityAt = parseInstant(row.lastActivityAt),
                    latest = row.latest?.toModel(),
                )
            },
            nextCursor = dto.nextCursor,
        )
    }

    override suspend fun dailyReview(dateIso: String): ApiResult<NotebookReviewDeck> =
        guardedNotebookCall { remote ->
            val dto = unwrap<NotebookReviewResponseDto>(
                remote.review(date = dateIso),
                markMissing = { notebookRouteMissing = true },
            )
            NotebookReviewDeck(
                items = dto.items.mapNotNull { it.toModel() as? NotebookEntry.Highlight },
                books = dto.books.toBookMap(),
            )
        }

    override suspend fun shuffleReview(seed: Int, filter: NotebookFilter): ApiResult<NotebookReviewDeck> =
        guardedNotebookCall { remote ->
            val dto = unwrap<NotebookReviewResponseDto>(
                remote.review(
                    seed = seed,
                    starred = filter.starredOnly.takeIf { it },
                    colors = filter.colors.takeIf { it.isNotEmpty() }?.joinToString(","),
                    hasNote = filter.hasNoteOnly.takeIf { it },
                    bookId = filter.bookId?.bookOrbit(),
                    q = filter.query.trim().takeIf { it.isNotEmpty() },
                ),
                markMissing = { notebookRouteMissing = true },
            )
            NotebookReviewDeck(
                items = dto.items.mapNotNull { it.toModel() as? NotebookEntry.Highlight },
                books = dto.books.toBookMap(),
            )
        }

    override suspend fun onThisDay(dateIso: String, timeZoneId: String): ApiResult<NotebookOnThisDay> =
        guardedNotebookCall { remote ->
            val dto = unwrap<NotebookOnThisDayResponseDto>(
                remote.onThisDay(date = dateIso, timeZone = timeZoneId),
                markMissing = { notebookRouteMissing = true },
            )
            NotebookOnThisDay(
                date = dto.date,
                years = dto.years.map { year ->
                    NotebookOnThisDayYear(
                        year = year.year,
                        items = year.items.mapNotNull { it.toModel() },
                    )
                },
                books = dto.books.toBookMap(),
            )
        }

    override suspend fun annotationColorNames(): ApiResult<Map<String, String>> {
        if (colorsRouteMissing || !features.supportsAttestedRoutes()) return ApiResult.Success(emptyMap())
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        val result = errors.call(CallKind.Authenticated) {
            val response = remote.annotationColorNames()
            if (!response.status.isSuccess()) {
                val handled = checkSilentError(response) { colorsRouteMissing = true }
                if (handled) return@call emptyMap()
            }
            response.bodyOrThrow<AnnotationColorNamesDto>().settings.names
                .entries
                .associate { (k, v) -> k.uppercase() to v }
        }
        return result
    }

    override suspend fun saveAnnotationColorNames(names: Map<String, String>): ApiResult<Unit> {
        if (colorsRouteMissing || !features.supportsAttestedRoutes()) return ApiResult.Failure(ApiError.NotFound)
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        val sanitized = names.entries
            .mapNotNull { (k, v) ->
                val trimmed = v.trim().take(NotebookRepository.MaxColorNameLength)
                if (trimmed.isEmpty()) null else k.uppercase() to trimmed
            }
            .take(NotebookRepository.MaxNamedColors)
            .toMap()
        return errors.call(CallKind.Authenticated) {
            val payload = AnnotationColorNamesDto(settings = AnnotationColorNamesPayloadDto(names = sanitized))
            val response = remote.saveAnnotationColorNames(payload)
            if (!response.status.isSuccess()) {
                val handled = checkSilentError(response) { colorsRouteMissing = true }
                if (handled) {
                    throw BookOrbitHttpException(HttpNotFound)
                }
            }
        }
    }

    private suspend fun <T> guardedNotebookCall(block: suspend (NotebookApi) -> T): ApiResult<T> {
        if (notebookRouteMissing || !features.supportsAttestedRoutes()) {
            return ApiResult.Failure(ApiError.NotFound)
        }
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        return errors.call(CallKind.Authenticated) { block(remote) }
    }

    private suspend inline fun <reified T> unwrap(response: HttpResponse, noinline markMissing: () -> Unit): T {
        if (!response.status.isSuccess()) {
            val handled = checkSilentError(response, markMissing)
            if (handled) throw BookOrbitHttpException(HttpNotFound)
        }
        return response.bodyOrThrow()
    }

    private suspend fun checkSilentError(response: HttpResponse, markMissing: () -> Unit): Boolean {
        val bodyText = response.readErrorBody()
        val checkEx = BookOrbitHttpException(response.status.value, bodyText)
        if (errors.isAttestationRefused(checkEx)) {
            features.markAttestedRoutesLocked()
            return true
        }
        if (response.status.value == HttpNotFound) {
            markMissing()
            return true
        }
        throw checkEx
    }
}

private fun Map<String, NotebookBookLabelDto>.toBookMap(): Map<BookId, NotebookBookLabel> =
    values.associate { dto ->
        val id = bookIdOf(dto.id)
        id to dto.toModel()
    }

private fun NotebookBookLabelDto.toModel(): NotebookBookLabel = NotebookBookLabel(
    id = bookIdOf(id),
    title = title.orEmpty(),
    author = author,
    hasCover = hasCover,
    coverVersion = coverVersion,
    coverAspectRatio = coverAspectRatio,
    readFileFormat = readFileFormat,
    hasAudio = hasAudio,
)

private fun NotebookEntryDto.toModel(): NotebookEntry? {
    val book = bookIdOf(bookId)
    val created = parseInstant(createdAt)
    val updated = parseInstant(updatedAt)
    val key = "$kind:$id"
    return when (kind) {
        "highlight" -> NotebookEntry.Highlight(
            key = key,
            bookId = book,
            createdAt = created,
            updatedAt = updated,
            text = text.orEmpty(),
            color = (color ?: DefaultHighlightHex).uppercase(),
            style = style ?: "highlight",
            note = note,
            chapterTitle = chapterTitle,
            origin = origin ?: "web",
            starred = starredAt != null,
        )
        "journal" -> NotebookEntry.Journal(
            key = key,
            bookId = book,
            createdAt = created,
            updatedAt = updated,
            body = body.orEmpty(),
            quote = quote,
            chapterTitle = chapterTitle,
            positionPercent = positionPercent,
            positionSeconds = positionSeconds?.toInt(),
        )
        "bookmark" -> NotebookEntry.Bookmark(
            key = key,
            bookId = book,
            createdAt = created,
            updatedAt = updated,
            title = title.orEmpty(),
            note = note,
            positionSeconds = positionSeconds?.toInt(),
            origin = origin ?: "web",
        )
        "review" -> NotebookEntry.Review(
            key = key,
            bookId = book,
            createdAt = created,
            updatedAt = updated,
            body = body.orEmpty(),
            rating = rating,
        )
        else -> null
    }
}

private fun parseInstant(raw: String): Instant =
    runCatching { Instant.parse(raw) }.getOrDefault(Instant.fromEpochMilliseconds(0))
