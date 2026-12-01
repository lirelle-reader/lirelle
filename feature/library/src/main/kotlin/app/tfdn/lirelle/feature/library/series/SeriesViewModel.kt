package app.tfdn.lirelle.feature.library.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.LibraryPreferences
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.Presentation
import app.tfdn.lirelle.core.library.model.SeriesBooks
import app.tfdn.lirelle.core.library.model.SeriesUnitClass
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
    val unitLoading: Boolean = false,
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
    private val selectedUnit = MutableStateFlow<SeriesUnitClass?>(null)
    private val unitLoading = MutableStateFlow(false)
    private val cachedByUnit = mutableMapOf<SeriesUnitClass?, SeriesBooks>()
    private var fetchJob: Job? = null

    val state: StateFlow<SeriesUiState> = combine(
        content,
        preferences.view(DetailPreferencesKey),
        selectedUnit,
        unitLoading,
    ) { content, prefs, unit, loading ->
        SeriesUiState(content, prefs.presentation, unit, loading)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SeriesUiState())

    init {
        load()
    }

    fun load() {
        fetchJob?.cancel()
        cachedByUnit.clear()
        val unit = selectedUnit.value
        fetchJob = viewModelScope.launch {
            unitLoading.value = false
            content.value = Loadable.Loading
            val result = repository.seriesBooks(seriesId, unit)
            if (result is ApiResult.Success) cachedByUnit[unit] = result.value
            content.value = result.toLoadable()
        }
    }

    /** Switches the active unit filter on mixed series, reusing already-fetched tabs without flashing the header. */
    fun onUnit(unit: SeriesUnitClass?) {
        if (unit == selectedUnit.value) return
        selectedUnit.value = unit
        fetchJob?.cancel()
        cachedByUnit[unit]?.let { cached ->
            unitLoading.value = false
            content.value = Loadable.Ready(cached)
            return
        }
        fetchJob = viewModelScope.launch {
            unitLoading.value = true
            val result = repository.seriesBooks(seriesId, unit)
            unitLoading.value = false
            if (result is ApiResult.Success) cachedByUnit[unit] = result.value
            content.value = result.toLoadable()
        }
    }

    fun onPresentation(presentation: Presentation) {
        viewModelScope.launch { preferences.update(DetailPreferencesKey) { it.copy(presentation = presentation) } }
    }
}
