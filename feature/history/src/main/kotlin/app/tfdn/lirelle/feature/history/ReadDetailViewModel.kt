package app.tfdn.lirelle.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.network.ApiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val ReadIdKey = "readId"
private const val BookIdKey = "bookId"

/**
 * One read: its record (from the cache, null on a miss), its rating, editable, and its highlights and journal.
 * The read id comes from the navigation argument `readId`.
 */
@HiltViewModel
class ReadDetailViewModel @Inject constructor(
    private val repo: HistoryRepository,
    private val cache: ReadRecordCache,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    // The route carries the id's text: a SavedStateHandle cannot hold the id itself.
    private val readId = ReadId(checkNotNull(savedStateHandle.get<String>(ReadIdKey)) { "No read to show" })
    private val capabilities = repo.capabilities
    private val record = cache.get(readId)

    // The book's id comes as its text too, absent, null or empty when the book is unknown: read it defensively.
    private val navBookId: BookId? =
        (savedStateHandle.get<Any>(BookIdKey) as? String)?.takeIf { it.isNotEmpty() }?.let(::BookId)

    private val mutableState = MutableStateFlow(
        ReadDetailUiState(
            capabilities = capabilities,
            record = record,
            openBookId = record?.bookId ?: navBookId,
            rating = if (capabilities.rating) RatingUi.Editable(record?.rating) else RatingUi.Hidden,
            marks = if (capabilities.marks) MarksUi.Loading else MarksUi.Hidden,
        ),
    )
    val state: StateFlow<ReadDetailUiState> = mutableState.asStateFlow()

    init {
        loadMarks()
        if (capabilities.rating) {
            viewModelScope.launch {
                val halfStars = repo.supportsHalfStarRatings()
                mutableState.update { state ->
                    val current = state.rating as? RatingUi.Editable ?: return@update state
                    state.copy(rating = current.copy(halfStars = halfStars))
                }
            }
        }
    }

    /** Sets the rating to [target] stars (`0.5..5`, or `1..5` without half-stars), or null to clear it. */
    fun setRating(target: Float?) {
        val current = state.value.rating as? RatingUi.Editable ?: return
        if (current.saving) return
        mutableState.update { it.copy(rating = current.copy(stars = target, saving = true, error = false)) }
        viewModelScope.launch {
            val next = when (val result = repo.setRating(readId, target)) {
                is ApiResult.Success -> {
                    cache.updateRating(readId, result.value.rating)
                    current.copy(stars = result.value.rating, saving = false, error = false)
                }
                is ApiResult.Failure -> current.copy(saving = false, error = true)
            }
            mutableState.update { state ->
                val latestHalf = (state.rating as? RatingUi.Editable)?.halfStars ?: next.halfStars
                state.copy(rating = next.copy(halfStars = latestHalf))
            }
        }
    }

    fun retryMarks() = loadMarks()

    private fun loadMarks() {
        if (!capabilities.marks) return
        mutableState.update { it.copy(marks = MarksUi.Loading) }
        viewModelScope.launch {
            val next = when (val result = repo.marks(readId)) {
                is ApiResult.Success -> MarksUi.Loaded(result.value)
                is ApiResult.Failure -> MarksUi.Error
            }
            mutableState.update { it.copy(marks = next) }
        }
    }
}
