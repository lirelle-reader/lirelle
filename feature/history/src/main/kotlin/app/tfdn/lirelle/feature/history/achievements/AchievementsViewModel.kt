package app.tfdn.lirelle.feature.history.achievements

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.model.AchievementCatalogue
import app.tfdn.lirelle.core.library.model.AchievementHint
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** UI state for the dedicated Achievements catalogue screen. */
data class AchievementsUiState(
    val supported: Boolean = false,
    val loading: Boolean = false,
    val loadError: Boolean = false,
    val catalogue: AchievementCatalogue? = null,
    val hints: List<AchievementHint> = emptyList(),
    val selectedCategoryKey: String? = null,
    val statusFilter: AchievementStatusFilter = AchievementStatusFilter.All,
    val selectedCardId: String? = null,
) {
    val cards: List<AchievementCardModel>
        get() = catalogue?.let {
            groupAchievements(it, hints, selectedCategoryKey, statusFilter)
        }.orEmpty()

    val selectedCard: AchievementCardModel?
        get() = selectedCardId?.let { id -> cards.firstOrNull { it.id == id } }
}

@Inject
@ViewModelKey(AchievementsViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class AchievementsViewModel(
    private val repository: AchievementsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AchievementsUiState(supported = repository.supported))
    val state: StateFlow<AchievementsUiState> = _state.asStateFlow()

    private var loadGeneration = 0L

    init {
        if (repository.supported) {
            refresh()
        }
    }

    /** Silently reloads catalogue and hints when returning from a book or reader. */
    fun refreshOnResume() {
        if (repository.supported && _state.value.catalogue != null && !_state.value.loading) {
            refresh()
        }
    }

    fun refresh() {
        if (!repository.supported) return
        val myGen = ++loadGeneration
        _state.update { it.copy(loading = true, loadError = false) }
        viewModelScope.launch {
            val catalogueDeferred = async { repository.catalogue() }
            val hintsDeferred = async { repository.hints() }
            val catalogueResult = catalogueDeferred.await()
            val hintsResult = hintsDeferred.await()
            if (myGen != loadGeneration) return@launch
            when (catalogueResult) {
                is ApiResult.Success -> {
                    val hints = (hintsResult as? ApiResult.Success)?.value.orEmpty()
                    _state.update { cur ->
                        cur.copy(
                            supported = true,
                            loading = false,
                            loadError = false,
                            catalogue = catalogueResult.value,
                            hints = hints,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    val notSupported = catalogueResult.error == ApiError.NotFound
                    _state.update { cur ->
                        cur.copy(
                            supported = !notSupported,
                            loading = false,
                            loadError = !notSupported,
                        )
                    }
                }
            }
        }
    }

    fun selectCategory(categoryKey: String?) {
        _state.update { it.copy(selectedCategoryKey = categoryKey) }
    }

    fun selectStatusFilter(filter: AchievementStatusFilter) {
        _state.update { it.copy(statusFilter = filter) }
    }

    fun selectCard(cardId: String?) {
        _state.update { it.copy(selectedCardId = cardId) }
    }
}
