package app.tfdn.lirelle.core.library

import app.tfdn.lirelle.core.library.model.NotebookBooksPage
import app.tfdn.lirelle.core.library.model.NotebookEntriesPage
import app.tfdn.lirelle.core.library.model.NotebookFilter
import app.tfdn.lirelle.core.library.model.NotebookOnThisDay
import app.tfdn.lirelle.core.library.model.NotebookOverview
import app.tfdn.lirelle.core.library.model.NotebookReviewDeck
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult

/** Server-agnostic contract for the library-wide Notebook and synced annotation colour names. */
interface NotebookRepository {
    /** Whether the current source may expose the library-wide Notebook and annotation colour names. */
    val supported: Boolean

    suspend fun overview(filter: NotebookFilter = NotebookFilter()): ApiResult<NotebookOverview>

    suspend fun entries(
        filter: NotebookFilter = NotebookFilter(),
        cursor: String? = null,
        limit: Int = DefaultEntriesPageSize,
    ): ApiResult<NotebookEntriesPage>

    suspend fun books(
        query: String = "",
        cursor: String? = null,
        limit: Int = DefaultBooksPageSize,
    ): ApiResult<NotebookBooksPage>

    suspend fun dailyReview(dateIso: String): ApiResult<NotebookReviewDeck>

    suspend fun shuffleReview(seed: Int, filter: NotebookFilter = NotebookFilter()): ApiResult<NotebookReviewDeck>

    suspend fun onThisDay(dateIso: String, timeZoneId: String): ApiResult<NotebookOnThisDay>

    suspend fun annotationColorNames(): ApiResult<Map<String, String>>

    suspend fun saveAnnotationColorNames(names: Map<String, String>): ApiResult<Unit>

    companion object {
        const val DefaultEntriesPageSize = 40
        const val DefaultBooksPageSize = 30
        const val MaxColorNameLength = 40
        const val MaxNamedColors = 32
    }
}

/** No-op implementation for sources without a library-wide Notebook (Komga, Kavita, Audiobookshelf). */
object NoOpNotebookRepository : NotebookRepository {
    override val supported: Boolean = false

    override suspend fun overview(filter: NotebookFilter): ApiResult<NotebookOverview> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun entries(
        filter: NotebookFilter,
        cursor: String?,
        limit: Int,
    ): ApiResult<NotebookEntriesPage> = ApiResult.Failure(ApiError.NotFound)

    override suspend fun books(
        query: String,
        cursor: String?,
        limit: Int,
    ): ApiResult<NotebookBooksPage> = ApiResult.Failure(ApiError.NotFound)

    override suspend fun dailyReview(dateIso: String): ApiResult<NotebookReviewDeck> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun shuffleReview(seed: Int, filter: NotebookFilter): ApiResult<NotebookReviewDeck> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun onThisDay(dateIso: String, timeZoneId: String): ApiResult<NotebookOnThisDay> =
        ApiResult.Failure(ApiError.NotFound)

    override suspend fun annotationColorNames(): ApiResult<Map<String, String>> = ApiResult.Success(emptyMap())

    override suspend fun saveAnnotationColorNames(names: Map<String, String>): ApiResult<Unit> =
        ApiResult.Failure(ApiError.NotFound)
}
