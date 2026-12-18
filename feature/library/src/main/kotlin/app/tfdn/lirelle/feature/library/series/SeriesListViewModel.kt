package app.tfdn.lirelle.feature.library.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.library.LibraryChoice
import app.tfdn.lirelle.core.library.LibraryPreferences
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.model.Series
import app.tfdn.lirelle.core.library.model.SeriesProgressFilter
import app.tfdn.lirelle.core.library.model.SeriesSort
import app.tfdn.lirelle.core.library.model.ServerLibrary
import app.tfdn.lirelle.core.library.model.SortDirection
import app.tfdn.lirelle.core.library.model.arranged
import app.tfdn.lirelle.core.library.shownLibrary
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.ui.Loadable
import app.tfdn.lirelle.core.ui.toLoadable
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * [series] is already sorted and filtered; they are those of [library], null for every library.
 *
 * @property showCounts whether the source gives each series its numbers of books and of books read: without them
 *   the tiles have no progress line, and neither the sorts made of them nor the progress filter are offered.
 */
data class SeriesListUiState(
    val series: Loadable<List<Series>> = Loadable.Loading,
    val sort: SeriesSort = SeriesSort.Name,
    val direction: SortDirection = SortDirection.Ascending,
    val filter: SeriesProgressFilter? = null,
    val refreshing: Boolean = false,
    val library: ServerLibrary? = null,
    val showCounts: Boolean = true,
) {
    /** The sorts the menu offers, in their order. */
    val sorts: List<SeriesSort> get() = seriesSorts(showCounts)
}

/** The sorts made of a series' numbers of books, offered only when the source gives them. */
private val CountSorts = setOf(SeriesSort.BookCount, SeriesSort.UnreadCount, SeriesSort.Progress)

/** Every sort with the counts, the others without. */
internal fun seriesSorts(showCounts: Boolean): List<SeriesSort> =
    if (showCounts) SeriesSort.entries else SeriesSort.entries - CountSorts

/** A name reads best from A; the counts and dates are looked at from the largest. */
internal val SeriesSort.defaultDirection: SortDirection
    get() = if (this == SeriesSort.Name) SortDirection.Ascending else SortDirection.Descending

private const val PreferencesKey = "series"

@Inject
@ViewModelKey(SeriesListViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class SeriesListViewModel(
    capabilities: SourceCapabilities,
    private val repository: LibraryRepository,
    private val preferences: LibraryPreferences,
    choice: LibraryChoice,
) : ViewModel() {

    private val showCounts = capabilities.seriesCounts
    private val loaded = MutableStateFlow<Loadable<List<Series>>>(Loadable.Loading)

    /** The library [loaded] is of. */
    private val shown = MutableStateFlow<ServerLibrary?>(null)
    private val filter = MutableStateFlow<SeriesProgressFilter?>(null)
    private val refreshing = MutableStateFlow(false)

    /** The library shown, null for all. */
    private val library: Flow<ServerLibrary?> = choice.shownLibrary(capabilities)

    val state: StateFlow<SeriesListUiState> = combine(
        loaded,
        shown,
        preferences.view(PreferencesKey),
        filter,
        refreshing,
    ) { loaded, shown, prefs, chosenFilter, refreshing ->
        val stored = SeriesSort.entries.firstOrNull { it.name == prefs.sort }
        // A sort kept from before that is not offered gives way to the name's, in the name's direction.
        val offered = stored?.takeIf { it in seriesSorts(showCounts) }
        val sort = offered ?: SeriesSort.Name
        val direction = when (prefs.descending.takeUnless { stored != null && offered == null }) {
            null -> sort.defaultDirection
            true -> SortDirection.Descending
            false -> SortDirection.Ascending
        }
        // Without the counts there is no progress to filter on.
        val filter = chosenFilter.takeIf { showCounts }
        val arranged = when (loaded) {
            is Loadable.Ready -> Loadable.Ready(loaded.value.arranged(sort, direction, filter))
            else -> loaded
        }
        SeriesListUiState(arranged, sort, direction, filter, refreshing, shown, showCounts)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SeriesListUiState(showCounts = showCounts))

    /** One more for each retry. */
    private val retries = MutableStateFlow(0)
    private var refresh: Job? = null

    init {
        // The first load, and one more for each retry and each other library chosen, or the same one under a
        // new name. What was under way is dropped, a refresh too: its answer would be about the list left, and
        // it is not shown over the load.
        viewModelScope.launch {
            combine(library, retries) { library, _ -> library }.collectLatest { library ->
                refresh?.cancel()
                refreshing.value = false
                loaded.value = Loadable.Loading
                shown.value = library
                loaded.value = repository.series(library = library).toLoadable()
            }
        }
    }

    /** A retry: the list is replaced by the loading state. */
    fun load() = retries.update { it + 1 }

    /** Pull to refresh: the list stays; a failed refresh leaves it as it was. */
    fun refresh() {
        refresh?.cancel()
        refresh = viewModelScope.launch {
            refreshing.value = true
            val result = repository.series(library = library.first())
            if (result is ApiResult.Success || loaded.value !is Loadable.Ready) loaded.value = result.toLoadable()
            refreshing.value = false
        }
    }

    fun onSort(sort: SeriesSort) {
        val current = state.value
        val descending = if (sort == current.sort) {
            current.direction == SortDirection.Ascending
        } else {
            sort.defaultDirection == SortDirection.Descending
        }
        viewModelScope.launch {
            preferences.update(PreferencesKey) { it.copy(sort = sort.name, descending = descending) }
        }
    }

    fun onFilter(filter: SeriesProgressFilter?) {
        this.filter.value = filter
    }
}
