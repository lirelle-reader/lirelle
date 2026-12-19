package app.tfdn.lirelle.core.ui.storyguide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.library.model.ScopedStoryGuide
import app.tfdn.lirelle.core.library.model.StoryEntityKind
import app.tfdn.lirelle.core.library.model.StoryGuideCutoff
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.story_guide_close
import app.tfdn.lirelle.core.ui.resources.story_guide_scope_chapter
import app.tfdn.lirelle.core.ui.resources.story_guide_scope_full
import app.tfdn.lirelle.core.ui.resources.story_guide_scope_not_started
import app.tfdn.lirelle.core.ui.resources.story_guide_scope_percent
import app.tfdn.lirelle.core.ui.resources.story_guide_select_prompt
import app.tfdn.lirelle.core.ui.resources.story_guide_tab_recap
import app.tfdn.lirelle.core.ui.resources.story_guide_tab_world
import app.tfdn.lirelle.core.ui.resources.story_guide_title

const val StoryGuideModalTag = "story-guide-modal"
private val DialogMaxWidth = 860.dp
private val DialogMaxHeight = 680.dp
private val DialogCorner = 24.dp
private val MasterPaneWidth = 320.dp
private val PillCorner = 999.dp
private val TabCorner = 12.dp

internal enum class StoryGuideTab { Recap, World }

private class StoryGuideModalState(
    val selectedTab: StoryGuideTab,
    val onSelectTab: (StoryGuideTab) -> Unit,
    val searchQuery: String,
    val onSearchChange: (String) -> Unit,
    val selectedKind: StoryEntityKind?,
    val onSelectKind: (StoryEntityKind?) -> Unit,
    val selectedEntityKey: String?,
    val onSelectEntity: (String?) -> Unit,
)

/**
 * Modal presenting a spoiler-free [ScopedStoryGuide].
 * Uses a full-height [ModalBottomSheet] on compact phones and a centered [Dialog] on tablets,
 * with a two-pane master-detail split for the Cast & World tab on expanded screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryGuideModal(
    bookTitle: String,
    guide: ScopedStoryGuide,
    progressPercent: Int?,
    onDismiss: () -> Unit,
) {
    val defaultTab = remember(guide) {
        if (guide.summaries.isNotEmpty()) StoryGuideTab.Recap else StoryGuideTab.World
    }
    var selectedTab by rememberSaveable { mutableStateOf(defaultTab) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedKind by rememberSaveable { mutableStateOf<StoryEntityKind?>(null) }
    var selectedEntityKey by rememberSaveable { mutableStateOf<String?>(null) }
    val modalState = StoryGuideModalState(
        selectedTab = selectedTab,
        onSelectTab = { selectedTab = it },
        searchQuery = searchQuery,
        onSearchChange = { searchQuery = it },
        selectedKind = selectedKind,
        onSelectKind = { selectedKind = it },
        selectedEntityKey = selectedEntityKey,
        onSelectEntity = { selectedEntityKey = it },
    )

    val widthClass = LocalWindowWidthClass.current
    if (widthClass == WindowWidthClass.Compact) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
            modifier = Modifier.testTag(StoryGuideModalTag),
        ) {
            StoryGuideBody(
                bookTitle = bookTitle,
                guide = guide,
                progressPercent = progressPercent,
                splitPane = false,
                modalState = modalState,
                onDismiss = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f),
            )
        }
    } else {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                shape = RoundedCornerShape(DialogCorner),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = DialogMaxWidth)
                    .heightIn(max = DialogMaxHeight)
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .testTag(StoryGuideModalTag),
            ) {
                StoryGuideBody(
                    bookTitle = bookTitle,
                    guide = guide,
                    progressPercent = progressPercent,
                    splitPane = widthClass == WindowWidthClass.Expanded,
                    modalState = modalState,
                    onDismiss = onDismiss,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun StoryGuideBody(
    bookTitle: String,
    guide: ScopedStoryGuide,
    progressPercent: Int?,
    splitPane: Boolean,
    modalState: StoryGuideModalState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entitiesByKey = remember(guide.entities) { guide.entities.associateBy { it.key } }
    val selectedEntity = modalState.selectedEntityKey?.let(entitiesByKey::get)

    if (!splitPane && selectedEntity != null) {
        StoryGuideEntityDetailPane(
            entity = selectedEntity,
            onBack = { modalState.onSelectEntity(null) },
            onSelectEntity = modalState.onSelectEntity,
            modifier = modifier,
        )
        return
    }

    Column(modifier = modifier) {
        StoryGuideHeader(
            bookTitle = bookTitle,
            guide = guide,
            progressPercent = progressPercent,
            onDismiss = onDismiss,
        )
        StoryGuideTabBar(
            selected = modalState.selectedTab,
            onSelect = modalState.onSelectTab,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        when (modalState.selectedTab) {
            StoryGuideTab.Recap -> StoryGuideRecapList(
                guide = guide,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
            StoryGuideTab.World -> StoryGuideWorldArea(
                guide = guide,
                searchQuery = modalState.searchQuery,
                onSearchChange = modalState.onSearchChange,
                selectedKind = modalState.selectedKind,
                onSelectKind = modalState.onSelectKind,
                selectedEntityKey = modalState.selectedEntityKey
                    ?: if (splitPane) guide.entities.firstOrNull()?.key else null,
                onSelectEntity = modalState.onSelectEntity,
                splitPane = splitPane,
                entitiesByKey = entitiesByKey,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryGuideHeader(
    bookTitle: String,
    guide: ScopedStoryGuide,
    progressPercent: Int?,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.story_guide_title),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = bookTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.story_guide_close))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScopeBadge(guide = guide, progressPercent = progressPercent)
        }
    }
}

@Composable
private fun ScopeBadge(guide: ScopedStoryGuide, progressPercent: Int?) {
    val label = when (guide.cutoff) {
        StoryGuideCutoff.NotStarted -> stringResource(Res.string.story_guide_scope_not_started)
        StoryGuideCutoff.EndOfBook -> stringResource(Res.string.story_guide_scope_full)
        is StoryGuideCutoff.Position -> {
            val pos = guide.cutoff as StoryGuideCutoff.Position
            val chapter = guide.currentSectionTitle
            when {
                !chapter.isNullOrBlank() -> stringResource(Res.string.story_guide_scope_chapter, chapter)
                progressPercent != null -> stringResource(Res.string.story_guide_scope_percent, progressPercent)
                else -> stringResource(Res.string.story_guide_scope_chapter, pos.section + 1)
            }
        }
    }
    Surface(
        shape = RoundedCornerShape(PillCorner),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StoryGuideTabBar(
    selected: StoryGuideTab,
    onSelect: (StoryGuideTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TabPill(
            label = stringResource(Res.string.story_guide_tab_recap),
            selected = selected == StoryGuideTab.Recap,
            onClick = { onSelect(StoryGuideTab.Recap) },
            modifier = Modifier.weight(1f),
        )
        TabPill(
            label = stringResource(Res.string.story_guide_tab_world),
            selected = selected == StoryGuideTab.World,
            onClick = { onSelect(StoryGuideTab.World) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val fgColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(TabCorner),
        color = bgColor,
        contentColor = fgColor,
        border = BorderStroke(width = 1.dp, color = borderColor),
        modifier = modifier.semantics {
            this.selected = selected
            this.role = Role.Tab
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun StoryGuideWorldArea(
    guide: ScopedStoryGuide,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedKind: StoryEntityKind?,
    onSelectKind: (StoryEntityKind?) -> Unit,
    selectedEntityKey: String?,
    onSelectEntity: (String) -> Unit,
    splitPane: Boolean,
    entitiesByKey: Map<String, app.tfdn.lirelle.core.library.model.ScopedStoryEntity>,
    modifier: Modifier = Modifier,
) {
    if (!splitPane) {
        StoryGuideEntityListPane(
            guide = guide,
            searchQuery = searchQuery,
            onSearchChange = onSearchChange,
            selectedKind = selectedKind,
            onSelectKind = onSelectKind,
            selectedEntityKey = null,
            onSelectEntity = onSelectEntity,
            modifier = modifier,
        )
        return
    }
    Row(modifier = modifier) {
        StoryGuideEntityListPane(
            guide = guide,
            searchQuery = searchQuery,
            onSearchChange = onSearchChange,
            selectedKind = selectedKind,
            onSelectKind = onSelectKind,
            selectedEntityKey = selectedEntityKey,
            onSelectEntity = onSelectEntity,
            modifier = Modifier
                .width(MasterPaneWidth)
                .fillMaxHeight(),
        )
        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val detail = selectedEntityKey?.let(entitiesByKey::get)
        if (detail != null) {
            StoryGuideEntityDetailPane(
                entity = detail,
                onBack = null,
                onSelectEntity = onSelectEntity,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.story_guide_select_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
