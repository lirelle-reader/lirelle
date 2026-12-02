package app.tfdn.lirelle.feature.history

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.history.model.Highlight
import app.tfdn.lirelle.core.history.model.HistoryCapabilities
import app.tfdn.lirelle.core.history.model.HistoryPeriod
import app.tfdn.lirelle.core.history.model.RatingResult
import app.tfdn.lirelle.core.history.model.ReadMarks
import app.tfdn.lirelle.core.history.model.ReadOutcome
import app.tfdn.lirelle.core.history.model.ReadPage
import app.tfdn.lirelle.core.history.model.ReadingSummary
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.MarkId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.testing.MainDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

private const val ReadNumber = 7L

/** The read shown, as its route names it. */
private val Read = ReadId("7")

private val marks = ReadMarks(listOf(Highlight(MarkId("1"), "A line", null, "Chapter 1")), 1, emptyList(), 0)

private class FakeDetailHistory(override val capabilities: HistoryCapabilities = HistoryCapabilities.All) :
    HistoryRepository {
    val ratingCalls = mutableListOf<Float?>()
    val ratedReads = mutableListOf<ReadId>()
    val removedReads = mutableListOf<ReadId>()
    var marksCalls = 0
    var failMarks = false
    var failRating = false
    var removeFailure: ApiError? = null
    var halfStars = false
    var historyRemoval = false

    /** When set, [setRating] waits for it, so a test can look at the state while the call is in flight. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun log(
        period: HistoryPeriod,
        outcomes: Set<ReadOutcome>,
        newestFirst: Boolean,
        offset: Int,
        limit: Int,
    ): ApiResult<ReadPage> = error("unused")

    override suspend fun summary(period: HistoryPeriod): ApiResult<ReadingSummary> = error("unused")

    override suspend fun marks(readId: ReadId): ApiResult<ReadMarks> {
        marksCalls++
        return if (failMarks) ApiResult.Failure(ApiError.ServerFailed) else ApiResult.Success(marks)
    }

    override suspend fun setRating(readId: ReadId, stars: Float?): ApiResult<RatingResult> {
        ratedReads += readId
        ratingCalls += stars
        gate?.await()
        return if (failRating) {
            ApiResult.Failure(ApiError.ServerFailed)
        } else {
            ApiResult.Success(RatingResult(stars, false))
        }
    }

    override suspend fun supportsHalfStarRatings(): Boolean = halfStars

    override suspend fun supportsHistoryRemoval(): Boolean = historyRemoval

    override suspend fun remove(readId: ReadId): ApiResult<Unit> {
        removedReads += readId
        gate?.await()
        return removeFailure?.let { ApiResult.Failure(it) } ?: ApiResult.Success(Unit)
    }
}

class ReadDetailViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val repo = FakeDetailHistory()
    private val cache = ReadRecordCache().apply { put(listOf(readRecord(ReadNumber, "Book", rating = 2f))) }

    private fun viewModel(
        fake: FakeDetailHistory = repo,
        records: ReadRecordCache = cache,
        bookId: BookId? = null,
    ) = ReadDetailViewModel(fake, records, SavedStateHandle(mapOf("readId" to Read.value, "bookId" to bookId?.value)))

    @Test
    fun `it opens with the cached record, its rating and its marks`() = runTest {
        val state = viewModel().state.value

        assertThat(state.record).isEqualTo(cache.get(Read))
        assertThat(state.rating).isEqualTo(RatingUi.Editable(2f))
        assertThat(state.marks).isEqualTo(MarksUi.Loaded(marks))
    }

    @Test
    fun `enables half-star editing when the server supports half-star ratings`() = runTest {
        repo.halfStars = true

        val state = viewModel().state.value

        assertThat(state.rating).isEqualTo(RatingUi.Editable(2f, halfStars = true))
    }

    @Test
    fun `choosing a rating shows it at once and settles when saved`() = runTest {
        val gate = CompletableDeferred<Unit>()
        repo.gate = gate
        repo.halfStars = true
        val viewModel = viewModel()
        viewModel.state.test {
            assertThat(awaitItem().rating).isEqualTo(RatingUi.Editable(2f, halfStars = true))

            viewModel.setRating(3.5f)

            assertThat(awaitItem().rating).isEqualTo(RatingUi.Editable(3.5f, halfStars = true, saving = true))
            gate.complete(Unit)
            assertThat(awaitItem().rating).isEqualTo(RatingUi.Editable(3.5f, halfStars = true, saving = false))
        }
        assertThat(repo.ratingCalls).containsExactly(3.5f)
        // The read the route names, from its text.
        assertThat(repo.ratedReads).containsExactly(Read)
    }

    @Test
    fun `a failed save restores the previous rating and flags the error`() = runTest {
        repo.failRating = true
        val viewModel = viewModel()

        viewModel.setRating(5f)

        assertThat(viewModel.state.value.rating).isEqualTo(RatingUi.Editable(2f, saving = false, error = true))
    }

    @Test
    fun `clearing a rating sends null`() = runTest {
        val cache = ReadRecordCache().apply { put(listOf(readRecord(ReadNumber, "Book", rating = 5f))) }
        val viewModel = viewModel(records = cache)

        viewModel.setRating(null)

        assertThat(repo.ratingCalls).containsExactly(null)
        assertThat(viewModel.state.value.rating).isEqualTo(RatingUi.Editable(null))
    }

    @Test
    fun `a source without rating hides it and never saves one`() = runTest {
        val fake = FakeDetailHistory(HistoryCapabilities.All.copy(rating = false))
        val viewModel = viewModel(fake)

        viewModel.setRating(3f)

        assertThat(viewModel.state.value.rating).isEqualTo(RatingUi.Hidden)
        assertThat(fake.ratingCalls).isEmpty()
    }

    @Test
    fun `a source without marks hides them and never asks for them`() = runTest {
        val fake = FakeDetailHistory(HistoryCapabilities.All.copy(marks = false))
        val viewModel = viewModel(fake)

        viewModel.retryMarks()

        assertThat(viewModel.state.value.marks).isEqualTo(MarksUi.Hidden)
        assertThat(fake.marksCalls).isEqualTo(0)
    }

    @Test
    fun `failing marks are an error until a retry works`() = runTest {
        repo.failMarks = true
        val viewModel = viewModel()
        viewModel.state.test {
            assertThat(awaitItem().marks).isEqualTo(MarksUi.Error)
            repo.failMarks = false

            viewModel.retryMarks()

            assertThat(awaitItem().marks).isEqualTo(MarksUi.Loading)
            assertThat(awaitItem().marks).isEqualTo(MarksUi.Loaded(marks))
        }
    }

    @Test
    fun `a cache miss leaves no record but the rating and the marks still work`() = runTest {
        val viewModel = viewModel(records = ReadRecordCache())

        val state = viewModel.state.value
        assertThat(state.record).isNull()
        assertThat(state.rating).isEqualTo(RatingUi.Editable(null))
        assertThat(state.marks).isEqualTo(MarksUi.Loaded(marks))

        viewModel.setRating(3f)

        assertThat(viewModel.state.value.rating).isEqualTo(RatingUi.Editable(3f))
    }

    @Test
    fun `a saved rating reaches the cache`() = runTest {
        val viewModel = viewModel()

        viewModel.setRating(4f)

        assertThat(cache.get(Read)?.rating).isEqualTo(4f)
    }

    @Test
    fun `a failed save leaves the cache alone`() = runTest {
        repo.failRating = true

        viewModel().setRating(4f)

        assertThat(cache.get(Read)?.rating).isEqualTo(2f)
    }

    @Test
    fun `without a cached record the book comes from the route`() = runTest {
        val state = viewModel(records = ReadRecordCache(), bookId = BookId("55")).state.value

        assertThat(state.record).isNull()
        assertThat(state.openBookId).isEqualTo(BookId("55"))
    }

    @Test
    fun `with a cached record the book is the record's`() = runTest {
        val openBookId = viewModel(bookId = BookId("55")).state.value.openBookId

        assertThat(openBookId).isEqualTo(cache.get(Read)?.bookId)
        assertThat(openBookId).isNotEqualTo(BookId("55"))
    }

    @Test
    fun `without a record or a route book there is nothing to open`() = runTest {
        assertThat(viewModel(records = ReadRecordCache()).state.value.openBookId).isNull()
    }

    @Test
    fun `removal is hidden for live books, older servers, and sources without the capability`() = runTest {
        repo.historyRemoval = true
        assertThat(viewModel().state.value.removal).isEqualTo(RemovalUi.Hidden)

        val removedCache = ReadRecordCache().apply {
            put(listOf(readRecord(ReadNumber, "Deleted").copy(bookId = null, removed = true)))
        }
        repo.historyRemoval = false
        assertThat(viewModel(records = removedCache).state.value.removal).isEqualTo(RemovalUi.Hidden)

        val noCap = FakeDetailHistory(HistoryCapabilities.All.copy(removeDeleted = false)).apply {
            historyRemoval = true
        }
        assertThat(viewModel(fake = noCap, records = removedCache).state.value.removal).isEqualTo(RemovalUi.Hidden)
    }

    @Test
    fun `confirming removal deletes the entry, clears the cache, and signals navigation back`() = runTest {
        repo.historyRemoval = true
        val removedCache = ReadRecordCache().apply {
            put(listOf(readRecord(ReadNumber, "Deleted").copy(bookId = null, removed = true)))
        }
        val vm = viewModel(records = removedCache)
        assertThat(vm.state.value.removal).isEqualTo(RemovalUi.Available())

        vm.requestRemove()
        assertThat(vm.state.value.removal).isEqualTo(RemovalUi.Available(confirming = true))
        vm.dismissRemove()
        assertThat(vm.state.value.removal).isEqualTo(RemovalUi.Available(confirming = false))

        vm.requestRemove()
        removedCache.removals.test {
            vm.confirmRemove()
            assertThat(awaitItem()).isEqualTo(Read)
        }
        assertThat(repo.removedReads).containsExactly(Read)
        assertThat(removedCache.get(Read)).isNull()
        assertThat(vm.state.value.removedFromHistory).isTrue()
    }

    @Test
    fun `a failed removal stays on the detail screen and flags an error`() = runTest {
        repo.historyRemoval = true
        repo.removeFailure = ApiError.ServerFailed
        val removedCache = ReadRecordCache().apply {
            put(listOf(readRecord(ReadNumber, "Deleted").copy(bookId = null, removed = true)))
        }
        val vm = viewModel(records = removedCache)

        vm.requestRemove()
        vm.confirmRemove()

        assertThat(vm.state.value.removedFromHistory).isFalse()
        assertThat(vm.state.value.removal).isEqualTo(RemovalUi.Available(error = true))
        assertThat(removedCache.get(Read)).isNotNull()
    }

    @Test
    fun `a 404 on removal reconciles the cache and navigates back as already removed`() = runTest {
        repo.historyRemoval = true
        repo.removeFailure = ApiError.NotFound
        val removedCache = ReadRecordCache().apply {
            put(listOf(readRecord(ReadNumber, "Deleted").copy(bookId = null, removed = true)))
        }
        val vm = viewModel(records = removedCache)

        vm.requestRemove()
        removedCache.removals.test {
            vm.confirmRemove()
            assertThat(awaitItem()).isEqualTo(Read)
        }
        assertThat(removedCache.get(Read)).isNull()
        assertThat(vm.state.value.removedFromHistory).isTrue()
    }
}
