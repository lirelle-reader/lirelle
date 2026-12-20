package app.tfdn.lirelle.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import app.tfdn.lirelle.core.history.HistoryRepository
import app.tfdn.lirelle.core.history.ReadRecordCache
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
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
@AssistedInject
class ReadDetailViewModel(
    private val repo: HistoryRepository,
    private val cache: ReadRecordCache,
    @Assisted savedStateHandle: SavedStateHandle,
) : ViewModel() {

    @AssistedFactory
    @ViewModelAssistedFactoryKey(ReadDetailViewModel::class)
    @ContributesIntoMap(ViewModelScope::class)
    interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): ReadDetailViewModel =
            create(extras.createSavedStateHandle())

        fun create(savedStateHandle: SavedStateHandle): ReadDetailViewModel
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey(ManualFactory::class)
    @ContributesIntoMap(ViewModelScope::class)
    interface ManualFactory : ManualViewModelAssistedFactory {
        fun create(savedStateHandle: SavedStateHandle): ReadDetailViewModel
    }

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
        if (capabilities.removeDeleted && record?.removed == true) {
            viewModelScope.launch {
                if (repo.supportsHistoryRemoval()) {
                    mutableState.update { it.copy(removal = RemovalUi.Available()) }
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

    fun requestRemove() {
        mutableState.update { state ->
            val current = state.removal as? RemovalUi.Available ?: return@update state
            if (current.removing) return@update state
            state.copy(removal = current.copy(confirming = true, error = false))
        }
    }

    fun dismissRemove() {
        mutableState.update { state ->
            val current = state.removal as? RemovalUi.Available ?: return@update state
            state.copy(removal = current.copy(confirming = false))
        }
    }

    fun confirmRemove() {
        val current = state.value.removal as? RemovalUi.Available ?: return
        if (current.removing) return
        mutableState.update { it.copy(removal = current.copy(confirming = false, removing = true, error = false)) }
        viewModelScope.launch {
            val result = repo.remove(readId)
            val gone = result is ApiResult.Success || (result is ApiResult.Failure && result.error == ApiError.NotFound)
            if (gone) {
                cache.remove(readId)
                mutableState.update { it.copy(removedFromHistory = true) }
            } else {
                mutableState.update { it.copy(removal = RemovalUi.Available(error = true)) }
            }
        }
    }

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
