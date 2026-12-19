package app.tfdn.lirelle.core.ui.storyguide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.library.model.ScopedStoryEntity
import app.tfdn.lirelle.core.library.model.ScopedStoryGuide
import app.tfdn.lirelle.core.library.model.StoryEntityKind
import app.tfdn.lirelle.core.library.model.StoryGuideCutoff
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.story_guide_chapter_fallback
import app.tfdn.lirelle.core.ui.resources.story_guide_filter_all
import app.tfdn.lirelle.core.ui.resources.story_guide_filter_count
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_character
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_characters
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_event
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_events
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_group
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_groups
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_idea
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_ideas
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_object
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_objects
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_other
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_others
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_place
import app.tfdn.lirelle.core.ui.resources.story_guide_kind_places
import app.tfdn.lirelle.core.ui.resources.story_guide_recap_empty_in_progress
import app.tfdn.lirelle.core.ui.resources.story_guide_recap_empty_not_started
import app.tfdn.lirelle.core.ui.resources.story_guide_recap_footer
import app.tfdn.lirelle.core.ui.resources.story_guide_search_clear
import app.tfdn.lirelle.core.ui.resources.story_guide_search_placeholder
import app.tfdn.lirelle.core.ui.resources.story_guide_ties_count
import app.tfdn.lirelle.core.ui.resources.story_guide_world_empty_filter
import app.tfdn.lirelle.core.ui.resources.story_guide_world_empty_not_started

private val CardCorner = 14.dp
private val TagCorner = 999.dp

@Composable
internal fun StoryGuideRecapList(
    guide: ScopedStoryGuide,
    modifier: Modifier = Modifier,
) {
    if (guide.summaries.isEmpty()) {
        val message = if (guide.cutoff == StoryGuideCutoff.NotStarted) {
            stringResource(Res.string.story_guide_recap_empty_not_started)
        } else {
            stringResource(Res.string.story_guide_recap_empty_in_progress)
        }
        Box(
            modifier = modifier.padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(guide.summaries, key = { index, summary -> "${summary.sectionIndex}:$index" }) { _, summary ->
            Surface(
                shape = RoundedCornerShape(CardCorner),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = summary.sectionTitle
                            ?: stringResource(Res.string.story_guide_chapter_fallback, summary.sectionIndex + 1),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = summary.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (guide.cutoff != StoryGuideCutoff.EndOfBook) {
            item(key = "recap-footer") {
                Text(
                    text = stringResource(Res.string.story_guide_recap_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
internal fun StoryGuideEntityListPane(
    guide: ScopedStoryGuide,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedKind: StoryEntityKind?,
    onSelectKind: (StoryEntityKind?) -> Unit,
    selectedEntityKey: String?,
    onSelectEntity: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (guide.entities.isEmpty()) {
        Box(
            modifier = modifier.padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(Res.string.story_guide_world_empty_not_started),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val countsByKind = remember(guide.entities) {
        StoryEntityKind.entries.mapNotNull { kind ->
            val count = guide.entities.count { it.kind == kind }
            if (count > 0) kind to count else null
        }
    }
    val filtered = remember(guide.entities, searchQuery, selectedKind) {
        val needle = searchQuery.trim().lowercase()
        guide.entities.filter { entity ->
            val matchesKind = selectedKind == null || entity.kind == selectedKind
            val matchesQuery = needle.isEmpty() ||
                entity.name.lowercase().contains(needle) ||
                entity.aliases.any { it.lowercase().contains(needle) } ||
                entity.line.orEmpty().lowercase().contains(needle)
            matchesKind && matchesQuery
        }
    }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            singleLine = true,
            placeholder = {
                Text(
                    text = stringResource(Res.string.story_guide_search_placeholder),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Clear,
                            contentDescription = stringResource(Res.string.story_guide_search_clear),
                        )
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(CardCorner),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )

        if (countsByKind.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                item(key = "all") {
                    FilterChip(
                        selected = selectedKind == null,
                        onClick = { onSelectKind(null) },
                        label = { Text(stringResource(Res.string.story_guide_filter_all, guide.entities.size)) },
                    )
                }
                items(countsByKind, key = { it.first.name }) { (kind, count) ->
                    FilterChip(
                        selected = selectedKind == kind,
                        onClick = { onSelectKind(if (selectedKind == kind) null else kind) },
                        label = {
                            Text(stringResource(Res.string.story_guide_filter_count, kindPluralLabel(kind), count))
                        },
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.story_guide_world_empty_filter),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.key }) { entity ->
                    EntityCard(
                        entity = entity,
                        selected = entity.key == selectedEntityKey,
                        onClick = { onSelectEntity(entity.key) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntityCard(
    entity: ScopedStoryEntity,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(CardCorner),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = entity.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                KindBadge(entity.kind)
                if (entity.ties.isNotEmpty()) {
                    Text(
                        text = pluralStringResource(
                            Res.plurals.story_guide_ties_count,
                            entity.ties.size,
                            entity.ties.size,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val summary = entity.line ?: entity.profile
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun KindBadge(kind: StoryEntityKind) {
    Surface(
        shape = RoundedCornerShape(TagCorner),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = kindSingularLabel(kind),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
internal fun kindSingularLabel(kind: StoryEntityKind): String = stringResource(
    when (kind) {
        StoryEntityKind.Character -> Res.string.story_guide_kind_character
        StoryEntityKind.Place -> Res.string.story_guide_kind_place
        StoryEntityKind.Group -> Res.string.story_guide_kind_group
        StoryEntityKind.Event -> Res.string.story_guide_kind_event
        StoryEntityKind.Object -> Res.string.story_guide_kind_object
        StoryEntityKind.Idea -> Res.string.story_guide_kind_idea
        StoryEntityKind.Other -> Res.string.story_guide_kind_other
    },
)

@Composable
internal fun kindPluralLabel(kind: StoryEntityKind): String = stringResource(
    when (kind) {
        StoryEntityKind.Character -> Res.string.story_guide_kind_characters
        StoryEntityKind.Place -> Res.string.story_guide_kind_places
        StoryEntityKind.Group -> Res.string.story_guide_kind_groups
        StoryEntityKind.Event -> Res.string.story_guide_kind_events
        StoryEntityKind.Object -> Res.string.story_guide_kind_objects
        StoryEntityKind.Idea -> Res.string.story_guide_kind_ideas
        StoryEntityKind.Other -> Res.string.story_guide_kind_others
    },
)
