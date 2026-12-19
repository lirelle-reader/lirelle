package app.tfdn.lirelle.feature.library.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.model.Series
import app.tfdn.lirelle.core.library.model.SeriesProgressFilter
import app.tfdn.lirelle.core.library.model.SeriesSort
import app.tfdn.lirelle.core.ui.CollectionEdgePadding
import app.tfdn.lirelle.core.ui.EmptyMessage
import app.tfdn.lirelle.core.ui.LoadableContent
import app.tfdn.lirelle.feature.library.books.ChipRow
import app.tfdn.lirelle.feature.library.books.SortChip
import app.tfdn.lirelle.feature.library.books.TickedFilterChip
import app.tfdn.lirelle.feature.library.resources.Res
import app.tfdn.lirelle.feature.library.resources.filter_progress
import app.tfdn.lirelle.feature.library.resources.progress_all
import app.tfdn.lirelle.feature.library.resources.progress_complete
import app.tfdn.lirelle.feature.library.resources.progress_in_progress
import app.tfdn.lirelle.feature.library.resources.progress_not_started
import app.tfdn.lirelle.feature.library.resources.series_clear_filter
import app.tfdn.lirelle.feature.library.resources.series_count
import app.tfdn.lirelle.feature.library.resources.series_empty
import app.tfdn.lirelle.feature.library.resources.series_empty_filtered
import app.tfdn.lirelle.feature.library.resources.sort_book_count
import app.tfdn.lirelle.feature.library.resources.sort_name
import app.tfdn.lirelle.feature.library.resources.sort_progress
import app.tfdn.lirelle.feature.library.resources.sort_recent
import app.tfdn.lirelle.feature.library.resources.sort_unread_count
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val TileMinWidth = 150.dp

// A wide window gets larger tiles, not more of them: each tile already stacks three covers.
private val WideTileMinWidth = 200.dp
private val TileSpacing = 12.dp
private val WideTileSpacing = 16.dp
private const val PlaceholderTiles = 6

internal fun SeriesSort.labelRes(): StringResource = when (this) {
    SeriesSort.Name -> Res.string.sort_name
    SeriesSort.BookCount -> Res.string.sort_book_count
    SeriesSort.UnreadCount -> Res.string.sort_unread_count
    SeriesSort.RecentlyAdded -> Res.string.sort_recent
    SeriesSort.Progress -> Res.string.sort_progress
}

internal fun SeriesProgressFilter?.labelRes(): StringResource = when (this) {
    null -> Res.string.progress_all
    SeriesProgressFilter.NotStarted -> Res.string.progress_not_started
    SeriesProgressFilter.InProgress -> Res.string.progress_in_progress
    SeriesProgressFilter.Complete -> Res.string.progress_complete
}

@Composable
fun SeriesTab(
    onOpenSeries: (SeriesId) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
    viewModel: SeriesListViewModel = metroViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SeriesTabContent(
        state = state,
        onOpenSeries = onOpenSeries,
        onSort = viewModel::onSort,
        onFilter = viewModel::onFilter,
        onRetry = viewModel::load,
        onRefresh = {
            viewModel.refresh()
            onRefresh()
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesTabContent(
    state: SeriesListUiState,
    onOpenSeries: (SeriesId) -> Unit,
    onSort: (SeriesSort) -> Unit,
    onFilter: (SeriesProgressFilter?) -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = onRefresh, modifier = modifier) {
        LoadableContent(
            state = state.series,
            onRetry = onRetry,
            loading = { SeriesGrid { items(PlaceholderTiles) { SeriesPlaceholder() } } },
        ) { series ->
            // Another library's series start at the top: the server may answer before the loading is drawn, and
            // the grid would keep the place the list left was scrolled to.
            key(state.library?.id) { SeriesGrid(series, state, onOpenSeries, onSort, onFilter) }
        }
    }
}

/** The series under their bar, or why there is none. */
@Composable
private fun SeriesGrid(
    series: List<Series>,
    state: SeriesListUiState,
    onOpenSeries: (SeriesId) -> Unit,
    onSort: (SeriesSort) -> Unit,
    onFilter: (SeriesProgressFilter?) -> Unit,
) {
    SeriesGrid {
        item(key = "bar", span = { GridItemSpan(maxLineSpan) }) {
            SeriesBar(state, count = series.size, onSort = onSort, onFilter = onFilter)
        }
        if (series.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                NoSeries(filtered = state.filter != null, onClearFilter = { onFilter(null) })
            }
        }
        // A list's key must go in a Bundle: the id's text, not the id.
        items(series, key = { it.id.value }) {
            SeriesTile(it, showCounts = state.showCounts, onClick = { onOpenSeries(it.id) })
        }
    }
}

/** Why there is nothing: no series at all, or none for the filter, which can then be cleared from here. */
@Composable
private fun NoSeries(filtered: Boolean, onClearFilter: () -> Unit) {
    EmptyMessage(
        text = stringResource(if (filtered) Res.string.series_empty_filtered else Res.string.series_empty),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        actionLabel = if (filtered) stringResource(Res.string.series_clear_filter) else null,
        onAction = onClearFilter,
    )
}

@Composable
private fun SeriesGrid(content: LazyGridScope.() -> Unit) {
    val wide = LocalWindowWidthClass.current == WindowWidthClass.Expanded
    val spacing = if (wide) WideTileSpacing else TileSpacing
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (wide) WideTileMinWidth else TileMinWidth),
        contentPadding = PaddingValues(CollectionEdgePadding),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

@Composable
private fun SeriesBar(
    state: SeriesListUiState,
    count: Int,
    onSort: (SeriesSort) -> Unit,
    onFilter: (SeriesProgressFilter?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ChipRow(CollectionEdgePadding) {
            SortChip(
                label = stringResource(state.sort.labelRes()),
                direction = state.direction,
                options = state.sorts.map { it to stringResource(it.labelRes()) },
                selected = state.sort,
                onSelect = onSort,
            )
            // Without the series' counts there is no progress to filter on.
            if (state.showCounts) ProgressFilterChip(state.filter, onFilter)
        }
        Text(
            text = pluralStringResource(Res.plurals.series_count, count, count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One choice among "all" and the three progress states; ticked when not "all". */
@Composable
private fun ProgressFilterChip(current: SeriesProgressFilter?, onFilter: (SeriesProgressFilter?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options: List<SeriesProgressFilter?> = listOf(null) + SeriesProgressFilter.entries
    Box {
        TickedFilterChip(
            label = stringResource(Res.string.filter_progress),
            selected = current != null,
            onClick = { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes())) },
                    onClick = {
                        expanded = false
                        onFilter(option)
                    },
                    trailingIcon = { if (option == current) Icon(Icons.Outlined.Check, contentDescription = null) },
                )
            }
        }
    }
}
