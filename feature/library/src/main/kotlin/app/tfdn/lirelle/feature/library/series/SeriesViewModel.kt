package app.tfdn.lirelle.feature.library.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.LibraryPreferences
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.Presentation
import app.tfdn.lirelle.core.library.model.SeriesBooks
import app.tfdn.lirelle.core.library.model.SeriesUnitClass
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.ui.Loadable
import app.tfdn.lirelle.core.ui.toLoadable
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SeriesUiState(
    val content: Loadable<SeriesBooks> = Loadable.Loading,
    val presentation: Presentation = Presentation.Grid,
    val selectedUnit: SeriesUnitClass? = null,
    val loadedUnit: SeriesUnitClass? = null,
    val unitLoading: Boolean = false,
    val unitError: ApiError? = null,
)

private data class UnitFilterState(
    val selected: SeriesUnitClass? = null,
    val loaded: SeriesUnitClass? = null,
    val loading: Boolean = false,
    val error: ApiError? = null,
)

/** Series and author screens share one remembered presentation. */
internal const val DetailPreferencesKey = "detail"

@HiltViewModel(assistedFactory = SeriesViewModel.Factory::class)
class SeriesViewModel @AssistedInject constructor(
    @Assisted seriesIdText: String,
    private val repository: LibraryRepository,
    private val preferences: LibraryPreferences,
) : ViewModel() {

    /**
     * Given as its text: Hilt's generated factory is Java, which cannot pass a value class (the Kotlin name of a
     * function taking one is mangled).
     */
    @AssistedFactory
    interface Factory {
        fun create(seriesIdText: String): SeriesViewModel
    }

    private val seriesId = SeriesId(seriesIdText)

    private val content = MutableStateFlow<Loadable<SeriesBooks>>(Loadable.Loading)
    private val unitState = MutableStateFlow(UnitFilterState())
    private val cachedByUnit = mutableMapOf<SeriesUnitClass?, SeriesBooks>()
    private var fetchJob: Job? = null

    val state: StateFlow<SeriesUiState> = combine(
        content,
        preferences.view(DetailPreferencesKey),
        unitState,
    ) { content, prefs, units ->
        SeriesUiState(content, prefs.presentation, units.selected, units.loaded, units.loading, units.error)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SeriesUiState())

    init {
        load()
    }

    fun load() {
        fetchJob?.cancel()
        cachedByUnit.clear()
        val unit = unitState.value.selected
        fetchJob = viewModelScope.launch {
            unitState.value = UnitFilterState(selected = unit, loaded = unit)
            content.value = Loadable.Loading
            val result = repository.seriesBooks(seriesId, unit)
            if (result is ApiResult.Success) cachedByUnit[unit] = result.value
            content.value = result.toLoadable()
        }
    }

    /** Switches the active unit filter on mixed series, reusing already-fetched tabs without flashing the header. */
    fun onUnit(unit: SeriesUnitClass?) {
        val current = unitState.value
        if (unit == current.selected && current.error == null) return
        fetchJob?.cancel()
        cachedByUnit[unit]?.let { cached ->
            unitState.value = UnitFilterState(selected = unit, loaded = unit)
            content.value = Loadable.Ready(cached)
            return
        }
        unitState.value = current.copy(selected = unit, loading = true, error = null)
        fetchJob = viewModelScope.launch {
            when (val result = repository.seriesBooks(seriesId, unit)) {
                is ApiResult.Success -> {
                    cachedByUnit[unit] = result.value
                    unitState.value = UnitFilterState(selected = unit, loaded = unit)
                    content.value = Loadable.Ready(result.value)
                }
                is ApiResult.Failure -> {
                    if (content.value is Loadable.Ready) {
                        unitState.value = unitState.value.copy(loading = false, error = result.error)
                    } else {
                        unitState.value = unitState.value.copy(loading = false, error = null)
                        content.value = result.toLoadable()
                    }
                }
            }
        }
    }

    /** Retries the currently selected unit tab without discarding previously cached tabs. */
    fun retryUnit() = onUnit(unitState.value.selected)

    fun onPresentation(presentation: Presentation) {
        viewModelScope.launch { preferences.update(DetailPreferencesKey) { it.copy(presentation = presentation) } }
    }
}
