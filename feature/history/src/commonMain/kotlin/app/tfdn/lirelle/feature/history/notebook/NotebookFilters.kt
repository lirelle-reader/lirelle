package app.tfdn.lirelle.feature.history.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.NotebookEntryKind
import app.tfdn.lirelle.core.library.model.NotebookSort
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.notebook_active_book_filter
import app.tfdn.lirelle.feature.history.resources.notebook_chip_with_count
import app.tfdn.lirelle.feature.history.resources.notebook_clear_book_filter
import app.tfdn.lirelle.feature.history.resources.notebook_filter_section_colors
import app.tfdn.lirelle.feature.history.resources.notebook_filter_section_kinds
import app.tfdn.lirelle.feature.history.resources.notebook_filter_section_refine
import app.tfdn.lirelle.feature.history.resources.notebook_filter_starred
import app.tfdn.lirelle.feature.history.resources.notebook_filter_with_note
import app.tfdn.lirelle.feature.history.resources.notebook_kind_all
import app.tfdn.lirelle.feature.history.resources.notebook_kind_bookmark
import app.tfdn.lirelle.feature.history.resources.notebook_kind_highlight
import app.tfdn.lirelle.feature.history.resources.notebook_kind_journal
import app.tfdn.lirelle.feature.history.resources.notebook_kind_review
import app.tfdn.lirelle.feature.history.resources.notebook_search_clear
import app.tfdn.lirelle.feature.history.resources.notebook_search_placeholder
import app.tfdn.lirelle.feature.history.resources.notebook_sort_edited
import app.tfdn.lirelle.feature.history.resources.notebook_sort_newest
import app.tfdn.lirelle.feature.history.resources.notebook_sort_oldest
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Callbacks for modifying Notebook entries filters. */
internal data class NotebookFilters(
    val onQueryChange: (String) -> Unit,
    val onSelectKind: (NotebookEntryKind?) -> Unit,
    val onToggleColor: (String) -> Unit,
    val onToggleStarred: () -> Unit,
    val onToggleHasNote: () -> Unit,
    val onSelectSort: (NotebookSort) -> Unit,
    val onClearBookFilter: () -> Unit,
)

/** Filter panel used inline on phones and as a left sidebar on tablet landscape. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotebookFiltersSection(
    state: NotebookUiState,
    callbacks: NotebookFilters,
    showSectionHeaders: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = state.filter.query,
            onValueChange = callbacks.onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = {
                Text(
                    text = stringResource(Res.string.notebook_search_placeholder),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (state.filter.query.isNotEmpty()) {
                {
                    IconButton(onClick = { callbacks.onQueryChange("") }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(Res.string.notebook_search_clear),
                        )
                    }
                }
            } else {
                null
            },
        )

        state.activeBookTitle?.let { title ->
            InputChip(
                selected = true,
                onClick = callbacks.onClearBookFilter,
                label = { WrappingLabel(stringResource(Res.string.notebook_active_book_filter, title)) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(Res.string.notebook_clear_book_filter),
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }

        if (showSectionHeaders) {
            SectionLabel(stringResource(Res.string.notebook_filter_section_kinds))
        }
        KindFilterRow(state, callbacks.onSelectKind)

        val colors = state.overview?.colors.orEmpty()
        if (colors.isNotEmpty()) {
            if (showSectionHeaders) {
                SectionLabel(stringResource(Res.string.notebook_filter_section_colors))
            }
            ColorFilterRow(state, callbacks.onToggleColor)
        }

        if (showSectionHeaders) {
            SectionLabel(stringResource(Res.string.notebook_filter_section_refine))
        }
        RefineAndSortRow(state, callbacks)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KindFilterRow(
    state: NotebookUiState,
    onSelectKind: (NotebookEntryKind?) -> Unit,
) {
    val overview = state.overview
    val activeKind = state.filter.kinds.singleOrNull()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = activeKind == null,
            onClick = { onSelectKind(null) },
            label = {
                val allText = stringResource(Res.string.notebook_kind_all)
                WrappingLabel(
                    overview?.let { stringResource(Res.string.notebook_chip_with_count, allText, it.total) }
                        ?: allText,
                )
            },
        )
        KindChip(
            NotebookEntryKind.Highlight,
            Res.string.notebook_kind_highlight,
            overview?.highlights,
            activeKind,
            onSelectKind,
        )
        KindChip(
            NotebookEntryKind.Journal,
            Res.string.notebook_kind_journal,
            overview?.journal,
            activeKind,
            onSelectKind,
        )
        KindChip(
            NotebookEntryKind.Bookmark,
            Res.string.notebook_kind_bookmark,
            overview?.bookmarks,
            activeKind,
            onSelectKind,
        )
        KindChip(
            NotebookEntryKind.Review,
            Res.string.notebook_kind_review,
            overview?.reviews,
            activeKind,
            onSelectKind,
        )
    }
}

@Composable
private fun KindChip(
    kind: NotebookEntryKind,
    labelRes: StringResource,
    count: Int?,
    activeKind: NotebookEntryKind?,
    onSelect: (NotebookEntryKind?) -> Unit,
) {
    val base = stringResource(labelRes)
    FilterChip(
        selected = activeKind == kind,
        onClick = { onSelect(if (activeKind == kind) null else kind) },
        label = {
            WrappingLabel(
                if (count != null) stringResource(Res.string.notebook_chip_with_count, base, count) else base,
            )
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorFilterRow(
    state: NotebookUiState,
    onToggleColor: (String) -> Unit,
) {
    val colors = state.overview?.colors.orEmpty()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        colors.forEach { item ->
            val hex = item.color.uppercase()
            val label = resolvedColorLabel(hex, state.colorNames)
            FilterChip(
                selected = hex in state.filter.colors,
                onClick = { onToggleColor(hex) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(hex)),
                    )
                },
                label = {
                    WrappingLabel(stringResource(Res.string.notebook_chip_with_count, label, item.count))
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RefineAndSortRow(
    state: NotebookUiState,
    callbacks: NotebookFilters,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = state.filter.starredOnly,
            onClick = callbacks.onToggleStarred,
            leadingIcon = {
                Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = { WrappingLabel(stringResource(Res.string.notebook_filter_starred)) },
        )
        FilterChip(
            selected = state.filter.hasNoteOnly,
            onClick = callbacks.onToggleHasNote,
            label = { WrappingLabel(stringResource(Res.string.notebook_filter_with_note)) },
        )
        NotebookSort.entries.forEach { sort ->
            val res = when (sort) {
                NotebookSort.Newest -> Res.string.notebook_sort_newest
                NotebookSort.Oldest -> Res.string.notebook_sort_oldest
                NotebookSort.Edited -> Res.string.notebook_sort_edited
            }
            FilterChip(
                selected = state.filter.sort == sort,
                onClick = { callbacks.onSelectSort(sort) },
                label = { WrappingLabel(stringResource(res)) },
            )
        }
    }
}
