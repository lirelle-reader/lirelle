package app.tfdn.lirelle.feature.history.achievements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.AchievementCatalogue
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.achievements_empty_filter
import app.tfdn.lirelle.feature.history.resources.achievements_error_load
import app.tfdn.lirelle.feature.history.resources.achievements_filter_all_categories
import app.tfdn.lirelle.feature.history.resources.achievements_filter_category_item
import app.tfdn.lirelle.feature.history.resources.achievements_hero_percent
import app.tfdn.lirelle.feature.history.resources.achievements_percent_value
import app.tfdn.lirelle.feature.history.resources.achievements_ratio
import app.tfdn.lirelle.feature.history.resources.achievements_retry
import app.tfdn.lirelle.feature.history.resources.achievements_select_prompt
import app.tfdn.lirelle.feature.history.resources.achievements_status_all
import app.tfdn.lirelle.feature.history.resources.achievements_status_earned
import app.tfdn.lirelle.feature.history.resources.achievements_status_upcoming
import app.tfdn.lirelle.feature.history.resources.achievements_title
import app.tfdn.lirelle.feature.history.resources.history_back
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

internal const val AchievementsScreenTag = "achievements-screen"
internal const val AchievementsDetailSheetTag = "achievements-detail-sheet"

private val PhoneMaxWidth = 640.dp
private val TabletDetailWidth = 400.dp
private const val PercentFactor = 100f

/** Route for the dedicated Achievements catalogue screen. */
@Composable
fun AchievementsRoute(
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    viewModel: AchievementsViewModel = metroViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshOnResume()
    }
    LaunchedEffect(state.supported, state.loading) {
        if (!state.supported && !state.loading) onBack()
    }
    AchievementsScreen(
        state = state,
        onSelectCategory = viewModel::selectCategory,
        onSelectStatus = viewModel::selectStatusFilter,
        onSelectCard = viewModel::selectCard,
        onRefresh = viewModel::refresh,
        onBack = onBack,
        onOpenBook = onOpenBook,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AchievementsScreen(
    state: AchievementsUiState,
    onSelectCategory: (String?) -> Unit,
    onSelectStatus: (AchievementStatusFilter) -> Unit,
    onSelectCard: (String?) -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpanded = LocalWindowWidthClass.current == WindowWidthClass.Expanded
    Scaffold(
        modifier = modifier.testTag(AchievementsScreenTag),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.achievements_title),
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
        AchievementsBody(
            state = state,
            isExpanded = isExpanded,
            onSelectCategory = onSelectCategory,
            onSelectStatus = onSelectStatus,
            onSelectCard = onSelectCard,
            onRefresh = onRefresh,
            onOpenBook = onOpenBook,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        )
    }

    val sheetCard = if (!isExpanded) state.selectedCard else null
    if (sheetCard != null) {
        GripSheet(
            onDismissRequest = { onSelectCard(null) },
            modifier = Modifier.testTag(AchievementsDetailSheetTag),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                AchievementDetailContent(
                    card = sheetCard,
                    onOpenBook = { bookId ->
                        onSelectCard(null)
                        onOpenBook(bookId)
                    },
                )
            }
        }
    }
}

@Composable
private fun AchievementsBody(
    state: AchievementsUiState,
    isExpanded: Boolean,
    onSelectCategory: (String?) -> Unit,
    onSelectStatus: (AchievementStatusFilter) -> Unit,
    onSelectCard: (String?) -> Unit,
    onRefresh: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val catalogue = state.catalogue
    when {
        state.loading && catalogue == null -> Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        state.loadError && catalogue == null -> ErrorState(onRefresh, modifier)
        catalogue != null -> {
            val cards = state.cards
            if (isExpanded) {
                ExpandedAchievementsLayout(
                    catalogue = catalogue,
                    state = state,
                    cards = cards,
                    onSelectCategory = onSelectCategory,
                    onSelectStatus = onSelectStatus,
                    onSelectCard = onSelectCard,
                    onOpenBook = onOpenBook,
                    modifier = modifier,
                )
            } else {
                CompactAchievementsLayout(
                    catalogue = catalogue,
                    state = state,
                    cards = cards,
                    onSelectCategory = onSelectCategory,
                    onSelectStatus = onSelectStatus,
                    onSelectCard = onSelectCard,
                    modifier = modifier,
                )
            }
        }
    }
}

@Composable
private fun CompactAchievementsLayout(
    catalogue: AchievementCatalogue,
    state: AchievementsUiState,
    cards: List<AchievementCardModel>,
    onSelectCategory: (String?) -> Unit,
    onSelectStatus: (AchievementStatusFilter) -> Unit,
    onSelectCard: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.TopCenter) {
        AchievementCatalogueList(
            catalogue = catalogue,
            state = state,
            cards = cards,
            selectedCardId = null,
            onSelectCategory = onSelectCategory,
            onSelectStatus = onSelectStatus,
            onSelectCard = onSelectCard,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = PhoneMaxWidth),
        )
    }
}

@Composable
private fun ExpandedAchievementsLayout(
    catalogue: AchievementCatalogue,
    state: AchievementsUiState,
    cards: List<AchievementCardModel>,
    onSelectCategory: (String?) -> Unit,
    onSelectStatus: (AchievementStatusFilter) -> Unit,
    onSelectCard: (String?) -> Unit,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeCard = state.selectedCard ?: cards.firstOrNull()
    Row(
        modifier = modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AchievementCatalogueList(
            catalogue = catalogue,
            state = state,
            cards = cards,
            selectedCardId = activeCard?.id,
            onSelectCategory = onSelectCategory,
            onSelectStatus = onSelectStatus,
            onSelectCard = onSelectCard,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        Surface(
            modifier = Modifier
                .width(TabletDetailWidth)
                .fillMaxHeight()
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            if (activeCard != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                ) {
                    AchievementDetailContent(card = activeCard, onOpenBook = onOpenBook)
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.achievements_select_prompt),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AchievementCatalogueList(
    catalogue: AchievementCatalogue,
    state: AchievementsUiState,
    cards: List<AchievementCardModel>,
    selectedCardId: String?,
    onSelectCategory: (String?) -> Unit,
    onSelectStatus: (AchievementStatusFilter) -> Unit,
    onSelectCard: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "hero") { HeroProgressCard(catalogue) }
        item(key = "categories") {
            CategoryFilterStrip(catalogue, state.selectedCategoryKey, onSelectCategory)
        }
        item(key = "status") {
            StatusFilterRow(state.statusFilter, onSelectStatus)
        }
        if (cards.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.achievements_empty_filter),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(cards, key = { it.id }) { card ->
                AchievementCard(
                    card = card,
                    selected = card.id == selectedCardId,
                    onClick = { onSelectCard(card.id) },
                )
            }
        }
    }
}

@Composable
private fun HeroProgressCard(catalogue: AchievementCatalogue) {
    val total = catalogue.totalAvailable.coerceAtLeast(1)
    val fraction = (catalogue.totalEarned.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val percent = (fraction * PercentFactor).roundToInt()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        Res.string.achievements_ratio,
                        formatCount(catalogue.totalEarned),
                        formatCount(catalogue.totalAvailable),
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(Res.string.achievements_percent_value, percent),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.tertiary,
                strokeCap = StrokeCap.Round,
            )
            Text(
                text = stringResource(Res.string.achievements_hero_percent, percent),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CategoryFilterStrip(
    catalogue: AchievementCatalogue,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedKey == null,
            onClick = { onSelect(null) },
            label = {
                SingleLineLabel(
                    stringResource(
                        Res.string.achievements_filter_all_categories,
                        catalogue.totalEarned,
                        catalogue.totalAvailable,
                    ),
                )
            },
        )
        catalogue.categories.forEach { category ->
            FilterChip(
                selected = selectedKey == category.key,
                onClick = { onSelect(category.key) },
                label = {
                    SingleLineLabel(
                        stringResource(
                            Res.string.achievements_filter_category_item,
                            category.label,
                            category.earnedCount,
                            category.totalCount,
                        ),
                    )
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusFilterRow(
    selected: AchievementStatusFilter,
    onSelect: (AchievementStatusFilter) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AchievementStatusFilter.entries.forEach { filter ->
            val labelRes = when (filter) {
                AchievementStatusFilter.All -> Res.string.achievements_status_all
                AchievementStatusFilter.Earned -> Res.string.achievements_status_earned
                AchievementStatusFilter.Upcoming -> Res.string.achievements_status_upcoming
            }
            FilterChip(
                selected = selected == filter,
                onClick = { onSelect(filter) },
                label = { WrappingLabel(stringResource(labelRes)) },
            )
        }
    }
}

@Composable
private fun ErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.achievements_error_load),
                style = MaterialTheme.typography.bodyLarge,
            )
            OutlinedButton(onClick = onRetry) {
                WrappingLabel(stringResource(Res.string.achievements_retry))
            }
        }
    }
}
