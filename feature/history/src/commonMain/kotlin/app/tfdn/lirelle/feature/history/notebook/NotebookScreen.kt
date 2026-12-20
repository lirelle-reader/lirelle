package app.tfdn.lirelle.feature.history.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.NotebookBookLabel
import app.tfdn.lirelle.core.library.model.NotebookEntryKind
import app.tfdn.lirelle.core.library.model.NotebookSort
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.history_back
import app.tfdn.lirelle.feature.history.resources.notebook_colors_action
import app.tfdn.lirelle.feature.history.resources.notebook_entries_empty
import app.tfdn.lirelle.feature.history.resources.notebook_load_more
import app.tfdn.lirelle.feature.history.resources.notebook_tab_books
import app.tfdn.lirelle.feature.history.resources.notebook_tab_books_count
import app.tfdn.lirelle.feature.history.resources.notebook_tab_entries
import app.tfdn.lirelle.feature.history.resources.notebook_tab_entries_count
import app.tfdn.lirelle.feature.history.resources.notebook_tab_on_this_day
import app.tfdn.lirelle.feature.history.resources.notebook_tab_review
import app.tfdn.lirelle.feature.history.resources.notebook_title
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.stringResource

internal const val NotebookScreenTag = "notebook-screen"

private val PhoneMaxWidth = 680.dp
private val TabletFilterPaneWidth = 300.dp

/** Bundles all screen actions for [NotebookScreen] to keep parameter lists concise. */
data class NotebookScreenActions(
    val onSelectTab: (NotebookTab) -> Unit = {},
    val onQueryChange: (String) -> Unit = {},
    val onSelectKind: (NotebookEntryKind?) -> Unit = {},
    val onToggleColor: (String) -> Unit = {},
    val onToggleStarred: () -> Unit = {},
    val onToggleHasNote: () -> Unit = {},
    val onSelectSort: (NotebookSort) -> Unit = {},
    val onClearBookFilter: () -> Unit = {},
    val onLoadMoreEntries: () -> Unit = {},
    val onRetryEntries: () -> Unit = {},
    val onSelectBook: (NotebookBookLabel) -> Unit = {},
    val onLoadMoreBooks: () -> Unit = {},
    val onRetryBooks: () -> Unit = {},
    val onStepReview: (Int) -> Unit = {},
    val onShuffleReview: () -> Unit = {},
    val onRetryReview: () -> Unit = {},
    val onRetryOnThisDay: () -> Unit = {},
    val onOpenColorEditor: () -> Unit = {},
    val onCloseColorEditor: () -> Unit = {},
    val onSaveColorNames: (Map<String, String>) -> Unit = {},
)

/** Route for the library-wide Notebook screen. */
@Composable
fun NotebookRoute(
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    viewModel: NotebookViewModel = metroViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    LaunchedEffect(state.supported, state.entriesLoading, lifecycleState) {
        if (!state.supported && !state.entriesLoading && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            onBack()
        }
    }
    NotebookScreen(
        state = state,
        actions = NotebookScreenActions(
            onSelectTab = viewModel::selectTab,
            onQueryChange = viewModel::updateQuery,
            onSelectKind = viewModel::selectKind,
            onToggleColor = viewModel::toggleColor,
            onToggleStarred = viewModel::toggleStarred,
            onToggleHasNote = viewModel::toggleHasNote,
            onSelectSort = viewModel::selectSort,
            onClearBookFilter = viewModel::clearBookFilter,
            onLoadMoreEntries = viewModel::loadMoreEntries,
            onRetryEntries = viewModel::reloadEntriesAndOverview,
            onSelectBook = viewModel::filterByBook,
            onLoadMoreBooks = viewModel::loadMoreBooks,
            onRetryBooks = viewModel::loadBooks,
            onStepReview = viewModel::stepReview,
            onShuffleReview = viewModel::shuffleReview,
            onRetryReview = viewModel::loadDailyReview,
            onRetryOnThisDay = viewModel::loadOnThisDay,
            onOpenColorEditor = viewModel::openColorEditor,
            onCloseColorEditor = viewModel::closeColorEditor,
            onSaveColorNames = viewModel::saveColorNames,
        ),
        onBack = onBack,
        onOpenBook = onOpenBook,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookScreen(
    state: NotebookUiState,
    actions: NotebookScreenActions,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpanded = LocalWindowWidthClass.current == WindowWidthClass.Expanded
    Scaffold(
        modifier = modifier.testTag(NotebookScreenTag),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.notebook_title),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.history_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = actions.onOpenColorEditor) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = stringResource(Res.string.notebook_colors_action),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            NotebookTabStrip(state, actions.onSelectTab)
            when (state.activeTab) {
                NotebookTab.Entries -> NotebookEntriesTab(
                    state = state,
                    actions = actions,
                    isExpanded = isExpanded,
                    onOpenBook = onOpenBook,
                    modifier = Modifier.weight(1f),
                )
                NotebookTab.Books -> NotebookBooksTab(
                    state = state,
                    onSelectBook = actions.onSelectBook,
                    onOpenBook = onOpenBook,
                    onLoadMore = actions.onLoadMoreBooks,
                    onRetry = actions.onRetryBooks,
                    modifier = Modifier.weight(1f),
                )
                NotebookTab.Review -> NotebookReviewTab(
                    state = state,
                    onStep = actions.onStepReview,
                    onShuffle = actions.onShuffleReview,
                    onOpenBook = onOpenBook,
                    onRetry = actions.onRetryReview,
                    modifier = Modifier.weight(1f),
                )
                NotebookTab.OnThisDay -> NotebookOnThisDayTab(
                    state = state,
                    onOpenBook = onOpenBook,
                    onRetry = actions.onRetryOnThisDay,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (state.colorEditorOpen) {
        NotebookColorEditorModal(
            state = state,
            onDismiss = actions.onCloseColorEditor,
            onSave = actions.onSaveColorNames,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotebookTabStrip(state: NotebookUiState, onSelect: (NotebookTab) -> Unit) {
    val overview = state.overview
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        NotebookTab.entries.forEach { tab ->
            val label = when (tab) {
                NotebookTab.Entries -> overview?.let {
                    stringResource(Res.string.notebook_tab_entries_count, it.total)
                } ?: stringResource(Res.string.notebook_tab_entries)
                NotebookTab.Books -> overview?.let {
                    stringResource(Res.string.notebook_tab_books_count, it.books)
                } ?: stringResource(Res.string.notebook_tab_books)
                NotebookTab.Review -> stringResource(Res.string.notebook_tab_review)
                NotebookTab.OnThisDay -> stringResource(Res.string.notebook_tab_on_this_day)
            }
            FilterChip(
                selected = state.activeTab == tab,
                onClick = { onSelect(tab) },
                label = { WrappingLabel(label) },
            )
        }
    }
}

@Composable
private fun NotebookEntriesTab(
    state: NotebookUiState,
    actions: NotebookScreenActions,
    isExpanded: Boolean,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filterCallbacks = NotebookFilters(
        onQueryChange = actions.onQueryChange,
        onSelectKind = actions.onSelectKind,
        onToggleColor = actions.onToggleColor,
        onToggleStarred = actions.onToggleStarred,
        onToggleHasNote = actions.onToggleHasNote,
        onSelectSort = actions.onSelectSort,
        onClearBookFilter = actions.onClearBookFilter,
    )
    if (isExpanded) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                modifier = Modifier
                    .width(TabletFilterPaneWidth)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                ) {
                    NotebookFiltersSection(state, filterCallbacks, showSectionHeaders = true)
                }
            }
            NotebookEntriesFeed(
                state = state,
                actions = actions,
                includeInlineFilters = false,
                filterCallbacks = filterCallbacks,
                onOpenBook = onOpenBook,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    } else {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            NotebookEntriesFeed(
                state = state,
                actions = actions,
                includeInlineFilters = true,
                filterCallbacks = filterCallbacks,
                onOpenBook = onOpenBook,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = PhoneMaxWidth),
            )
        }
    }
}

@Composable
private fun NotebookEntriesFeed(
    state: NotebookUiState,
    actions: NotebookScreenActions,
    includeInlineFilters: Boolean,
    filterCallbacks: NotebookFilters,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (includeInlineFilters) {
            item(key = "filters") {
                NotebookFiltersSection(state, filterCallbacks, showSectionHeaders = false)
            }
        }
        when {
            state.entriesLoading && state.entries.isEmpty() -> item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.entriesError && state.entries.isEmpty() -> item(key = "error") {
                NotebookErrorBlock(actions.onRetryEntries)
            }
            state.entries.isEmpty() -> item(key = "empty") {
                NotebookEmptyBlock(stringResource(Res.string.notebook_entries_empty))
            }
            else -> {
                items(state.entries, key = { it.key }) { entry ->
                    NotebookEntryCard(
                        entry = entry,
                        book = state.entryBooks[entry.bookId],
                        colorNames = state.colorNames,
                        onOpenBook = onOpenBook,
                    )
                }
                if (state.entriesNextCursor != null) {
                    item(key = "load-more") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            OutlinedButton(
                                onClick = actions.onLoadMoreEntries,
                                enabled = !state.entriesLoadingMore,
                            ) {
                                WrappingLabel(stringResource(Res.string.notebook_load_more))
                            }
                        }
                    }
                }
            }
        }
    }
}
