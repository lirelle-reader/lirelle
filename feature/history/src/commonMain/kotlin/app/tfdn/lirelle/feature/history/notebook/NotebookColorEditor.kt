package app.tfdn.lirelle.feature.history.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.notebook_color_editor_error
import app.tfdn.lirelle.feature.history.resources.notebook_color_editor_placeholder
import app.tfdn.lirelle.feature.history.resources.notebook_color_editor_reset
import app.tfdn.lirelle.feature.history.resources.notebook_color_editor_save
import app.tfdn.lirelle.feature.history.resources.notebook_color_editor_subtitle
import app.tfdn.lirelle.feature.history.resources.notebook_color_editor_title
import org.jetbrains.compose.resources.stringResource

internal const val NotebookColorEditorTag = "notebook-color-editor"

/** Modal editor for custom synced annotation colour names (GripSheet on phone, Dialog on tablet). */
@Composable
internal fun NotebookColorEditorModal(
    state: NotebookUiState,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    val isExpanded = LocalWindowWidthClass.current == WindowWidthClass.Expanded
    val allHexes = remember(state.overview, state.colorNames) {
        buildList {
            addAll(BuiltInHighlightHexes)
            state.overview?.colors?.forEach { c ->
                val upper = c.color.uppercase()
                if (upper !in this) add(upper)
            }
            state.colorNames.keys.forEach { k ->
                val upper = k.uppercase()
                if (upper !in this) add(upper)
            }
        }
    }
    if (isExpanded) {
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                NotebookColorEditorContent(
                    hexes = allHexes,
                    initialNames = state.colorNames,
                    saving = state.colorEditorSaving,
                    error = state.colorEditorError,
                    onSave = onSave,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    } else {
        GripSheet(onDismissRequest = onDismiss) {
            NotebookColorEditorContent(
                hexes = allHexes,
                initialNames = state.colorNames,
                saving = state.colorEditorSaving,
                error = state.colorEditorError,
                onSave = onSave,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotebookColorEditorContent(
    hexes: List<String>,
    initialNames: Map<String, String>,
    saving: Boolean,
    error: Boolean,
    onSave: (Map<String, String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = remember {
        mutableStateMapOf<String, String>().apply {
            hexes.forEach { hex -> put(hex, initialNames[hex].orEmpty()) }
        }
    }
    val editedKeys = remember { mutableSetOf<String>() }
    LaunchedEffect(hexes, initialNames) {
        hexes.forEach { hex ->
            if (hex !in editedKeys) {
                draft[hex] = initialNames[hex].orEmpty()
            } else if (hex !in draft) {
                draft[hex] = ""
            }
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .testTag(NotebookColorEditorTag),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(Res.string.notebook_color_editor_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(Res.string.notebook_color_editor_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        hexes.forEach { hex ->
            val defaultLabel = defaultColorLabel(hex)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(hex))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                )
                OutlinedTextField(
                    value = draft[hex].orEmpty(),
                    onValueChange = { value ->
                        editedKeys.add(hex)
                        draft[hex] = value.take(NotebookRepository.MaxColorNameLength)
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = {
                        Text(stringResource(Res.string.notebook_color_editor_placeholder, defaultLabel))
                    },
                )
            }
        }
        if (error) {
            Text(
                text = stringResource(Res.string.notebook_color_editor_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    hexes.forEach {
                        editedKeys.add(it)
                        draft[it] = ""
                    }
                },
                enabled = !saving,
            ) {
                WrappingLabel(stringResource(Res.string.notebook_color_editor_reset))
            }
            Button(
                onClick = { onSave(draft.toMap()) },
                enabled = !saving,
            ) {
                WrappingLabel(stringResource(Res.string.notebook_color_editor_save))
            }
        }
    }
}
