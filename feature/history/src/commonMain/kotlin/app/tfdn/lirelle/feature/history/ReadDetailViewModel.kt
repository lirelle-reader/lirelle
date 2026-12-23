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
import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val ReadIdKey = "readId"
private const val BookIdKey = "bookId"

/** Supplies a prebuilt [SavedStateHandle] when [ReadDetailViewModel] is created outside Android Navigation. */
internal val ReadDetailSavedStateKey: CreationExtras.Key<SavedStateHandle> =
    object : CreationExtras.Key<SavedStateHandle> {}

/**
 * One read: its record (from the cache, null on a miss), its rating, editable, and its highlights and journal.
 * The read id comes from the navigation argument `readId`.
 */
@Suppress("TooManyFunctions")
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
            create(extras[ReadDetailSavedStateKey] ?: extras.createSavedStateHandle())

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
                val cawpileEnabled = repo.supportsCawpileRatings()
                val cawpileHalfStars = if (cawpileEnabled) repo.supportsCawpileHalfStars() else false
                mutableState.update { state ->
                    val current = state.rating as? RatingUi.Editable ?: return@update state
                    state.copy(
                        rating = current.copy(halfStars = halfStars),
                        cawpile = if (cawpileEnabled) {
                            CawpileUi.Available(record?.cawpile, halfStars = cawpileHalfStars)
                        } else {
                            CawpileUi.Hidden
                        },
                    )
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
        val cawpileSaving = (state.value.cawpile as? CawpileUi.Available)?.saving == true
        if (current.saving || cawpileSaving) return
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

    fun openCawpile() {
        mutableState.update { state ->
            val current = state.cawpile as? CawpileUi.Available ?: return@update state
            if ((state.rating as? RatingUi.Editable)?.saving == true) return@update state
            state.copy(cawpile = current.copy(sheetOpen = true, error = false))
        }
    }

    fun closeCawpile() {
        mutableState.update { state ->
            val current = state.cawpile as? CawpileUi.Available ?: return@update state
            if (current.saving) return@update state
            state.copy(cawpile = current.copy(sheetOpen = false, error = false))
        }
    }

    fun saveCawpile(variant: CawpileVariant, scores: CawpileScores) =
        persistCawpile(closeOnSuccess = true, updateStars = true, undoSnapshot = null) {
            repo.saveCawpile(readId, variant, scores)
        }

    fun matchCawpile() {
        val saved = (state.value.cawpile as? CawpileUi.Available)?.rating ?: return
        persistCawpile(closeOnSuccess = false, updateStars = true, undoSnapshot = null) {
            repo.saveCawpile(readId, saved.variant, saved.scores)
        }
    }

    fun removeCawpile() {
        val snapshot = (state.value.cawpile as? CawpileUi.Available)?.rating
        persistCawpile(closeOnSuccess = true, updateStars = false, undoSnapshot = snapshot) {
            repo.deleteCawpile(readId)
        }
    }

    fun undoRemoveCawpile() {
        val snapshot = (state.value.cawpile as? CawpileUi.Available)?.removedForUndo ?: return
        mutableState.update { state ->
            val current = state.cawpile as? CawpileUi.Available ?: return@update state
            state.copy(cawpile = current.copy(removedForUndo = null))
        }
        saveCawpile(snapshot.variant, snapshot.scores)
    }

    fun onRemovedCawpileUndoShown() {
        mutableState.update { state ->
            val current = state.cawpile as? CawpileUi.Available ?: return@update state
            state.copy(cawpile = current.copy(removedForUndo = null))
        }
    }

    private fun persistCawpile(
        closeOnSuccess: Boolean,
        updateStars: Boolean,
        undoSnapshot: CawpileRating?,
        call: suspend () -> ApiResult<app.tfdn.lirelle.core.history.model.CawpileReadResult>,
    ) {
        val current = state.value.cawpile as? CawpileUi.Available ?: return
        val ratingSaving = (state.value.rating as? RatingUi.Editable)?.saving == true
        if (current.saving || ratingSaving) return
        mutableState.update { it.copy(cawpile = current.copy(saving = true, error = false)) }
        viewModelScope.launch {
            when (val result = call()) {
                is ApiResult.Success -> {
                    cache.updateCawpile(readId, result.value.cawpile, result.value.rating, updateStars)
                    mutableState.update { state ->
                        val latestCawpile = (state.cawpile as? CawpileUi.Available) ?: current
                        val latestRating = state.rating as? RatingUi.Editable
                        state.copy(
                            rating = if (updateStars && latestRating != null) {
                                latestRating.copy(stars = result.value.rating, error = false)
                            } else {
                                state.rating
                            },
                            cawpile = latestCawpile.copy(
                                rating = result.value.cawpile,
                                sheetOpen = if (closeOnSuccess) false else latestCawpile.sheetOpen,
                                saving = false,
                                error = false,
                                removedForUndo = undoSnapshot,
                            ),
                        )
                    }
                }
                is ApiResult.Failure -> mutableState.update { state ->
                    val latestCawpile = (state.cawpile as? CawpileUi.Available) ?: current
                    state.copy(cawpile = latestCawpile.copy(saving = false, error = true))
                }
            }
        }
    }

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
