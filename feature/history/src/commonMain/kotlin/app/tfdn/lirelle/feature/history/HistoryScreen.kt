package app.tfdn.lirelle.feature.history

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.history.model.HistoryPeriod
import app.tfdn.lirelle.core.history.model.ReadOutcome
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.history_back
import app.tfdn.lirelle.feature.history.resources.history_empty
import app.tfdn.lirelle.feature.history.resources.history_empty_filtered
import app.tfdn.lirelle.feature.history.resources.history_outcome_abandoned
import app.tfdn.lirelle.feature.history.resources.history_outcome_completed
import app.tfdn.lirelle.feature.history.resources.history_outcome_skimmed
import app.tfdn.lirelle.feature.history.resources.history_period_all
import app.tfdn.lirelle.feature.history.resources.history_title
import app.tfdn.lirelle.feature.history.stats.HistoryTab
import app.tfdn.lirelle.feature.history.stats.HistoryTabStrip
import app.tfdn.lirelle.feature.history.stats.ReadingStatsPart
import app.tfdn.lirelle.feature.history.stats.ReadingStatsTab
import app.tfdn.lirelle.feature.history.stats.ReadingStatsViewModel
import app.tfdn.lirelle.feature.history.stats.YearReviewTab
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.stringResource

private val ContentMaxWidth = 600.dp

@Composable
fun HistoryRoute(
    onOpenRead: (readId: ReadId, bookId: BookId?) -> Unit,
    onBack: () -> Unit,
    onOpenAchievements: () -> Unit = {},
    viewModel: HistoryViewModel = metroViewModel(),
    statsViewModel: ReadingStatsViewModel = metroViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val statsState by statsViewModel.state.collectAsStateWithLifecycle()
    HistoryScreen(
        state = state,
        onSelectPeriod = viewModel::selectPeriod,
        onToggleOutcome = viewModel::toggleOutcome,
        onLoadMore = viewModel::loadMore,
        onOpenRead = onOpenRead,
        onBack = onBack,
        onRetrySummary = {
            viewModel.retrySummary()
            statsViewModel.reprobeSupport()
        },
        onRetryLog = {
            viewModel.retryLog()
            statsViewModel.reprobeSupport()
        },
        stats = ReadingStatsPart(
            state = statsState,
            onSelectTab = statsViewModel::selectTab,
            onRefresh = statsViewModel::refresh,
            onRetryGenres = statsViewModel::retryGenres,
            onSelectYear = statsViewModel::selectCalendarYear,
            onOpenDay = statsViewModel::openDay,
            onCloseDay = statsViewModel::closeDay,
            onSelectReviewYear = statsViewModel::selectReviewYear,
            onRetryYearReview = statsViewModel::retryYearReview,
        ),
        onOpenAchievements = onOpenAchievements,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onSelectPeriod: (HistoryPeriod) -> Unit,
    onToggleOutcome: (ReadOutcome) -> Unit,
    onLoadMore: () -> Unit,
    onOpenRead: (readId: ReadId, bookId: BookId?) -> Unit,
    onBack: () -> Unit,
    onRetrySummary: () -> Unit,
    onRetryLog: () -> Unit,
    modifier: Modifier = Modifier,
    stats: ReadingStatsPart = ReadingStatsPart(),
    onOpenAchievements: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.history_title),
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
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (stats.state.supported) {
                HistoryTabStrip(
                    activeTab = stats.state.activeTab,
                    reviewYear = stats.state.reviewYear,
                    onSelect = stats.onSelectTab,
                )
            }
            when {
                stats.state.supported && stats.state.activeTab == HistoryTab.Stats -> ReadingStatsTab(
                    part = stats,
                    modifier = Modifier.weight(1f),
                    onOpenAchievements = onOpenAchievements,
                )

                stats.state.supported && stats.state.activeTab == HistoryTab.YearReview -> YearReviewTab(
                    part = stats,
                    modifier = Modifier.weight(1f),
                )

                else -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    LazyColumn(
                        modifier = Modifier.widthIn(max = ContentMaxWidth),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        item(key = "periods") { PeriodChips(state, onSelectPeriod) }
                        summaryItems(state, onRetrySummary)
                        if (state.capabilities.outcomes) {
                            item(key = "outcomes") { OutcomeChips(state.outcomes, onToggleOutcome) }
                        }
                        logItems(state, onLoadMore, onOpenRead, onRetryLog)
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodChips(state: HistoryUiState, onSelect: (HistoryPeriod) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val periods = listOf<Int?>(null) + state.years
        periods.forEach { year ->
            FilterChip(
                selected = state.period.year == year,
                onClick = { onSelect(HistoryPeriod(year)) },
                label = {
                    SingleLineLabel(
                        text = year?.toString() ?: stringResource(Res.string.history_period_all),
                    )
                },
            )
        }
    }
}

@Composable
private fun OutcomeChips(selected: Set<ReadOutcome>, onToggle: (ReadOutcome) -> Unit) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ReadOutcome.entries.forEach { outcome ->
            FilterChip(
                selected = outcome in selected,
                onClick = { onToggle(outcome) },
                label = { SingleLineLabel(outcomeLabel(outcome)) },
            )
        }
    }
}

private fun LazyListScope.summaryItems(state: HistoryUiState, onRetry: () -> Unit) {
    when (val summary = state.summary) {
        SummaryUi.Hidden -> Unit
        SummaryUi.Loading -> item(key = "summary") { LoadingBlock() }
        SummaryUi.Error -> item(key = "summary") { InlineError(onRetry) }
        is SummaryUi.Shown -> item(key = "summary") { SummaryCard(summary.summary, state.capabilities) }
    }
}

private fun LazyListScope.logItems(
    state: HistoryUiState,
    onLoadMore: () -> Unit,
    onOpenRead: (ReadId, BookId?) -> Unit,
    onRetryLog: () -> Unit,
) {
    when (val log = state.log) {
        LogUi.Loading -> item(key = "log") { LoadingBlock() }
        LogUi.Error -> item(key = "log") { InlineError(onRetryLog) }
        LogUi.Empty -> item(key = "log") {
            val narrowed = state.outcomes != setOf(ReadOutcome.Completed) || state.period.year != null
            EmptyBlock(stringResource(if (narrowed) Res.string.history_empty_filtered else Res.string.history_empty))
        }
        is LogUi.Loaded -> {
            log.sections.forEachIndexed { index, section ->
                item(key = "month-$index-${section.month}") { MonthHeader(section, state.capabilities) }
                // A key a Bundle can hold, apart from the other items' keys whatever the id's text.
                items(section.rows.size, key = { "read-${section.rows[it].id.value}" }) { index ->
                    ReadRow(section.rows[index], state.capabilities, onOpenRead)
                }
            }
            if (log.canLoadMore) {
                item(key = "more") { MoreItem(state, log, onLoadMore) }
            }
        }
    }
}

@Composable
internal fun outcomeLabel(outcome: ReadOutcome): String = stringResource(
    when (outcome) {
        ReadOutcome.Completed -> Res.string.history_outcome_completed
        ReadOutcome.Skimmed -> Res.string.history_outcome_skimmed
        ReadOutcome.Abandoned -> Res.string.history_outcome_abandoned
    },
)
