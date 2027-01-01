package app.tfdn.lirelle.feature.book

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.book_rating_close
import app.tfdn.lirelle.feature.book.resources.file_narration
import app.tfdn.lirelle.feature.book.resources.file_primary
import app.tfdn.lirelle.feature.book.resources.format_picker_description
import app.tfdn.lirelle.feature.book.resources.format_sheet_subtitle
import app.tfdn.lirelle.feature.book.resources.format_sheet_title
import org.jetbrains.compose.resources.stringResource

private val OptionMinHeight = 56.dp

/** Compact pill placed beneath the Read action ring when a book has at least two eligible text formats. */
@Composable
internal fun FormatPickerPill(activeFile: BookFile, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = fileShortLabel(activeFile)
    val description = stringResource(Res.string.format_picker_description, label)
    Surface(
        onClick = onClick,
        modifier = modifier
            .testTag(FormatPickerTag)
            .semantics { contentDescription = description },
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.semantics { hideFromAccessibility() },
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

internal fun formatOptionTag(fileId: FileId) = "format-option-${fileId.value}"

/** Modal bottom sheet letting the user pick which readable text/paged format the Read button opens. */
@Composable
internal fun FormatPickerModal(
    book: BookDetail,
    state: BookUiState,
    readAlongOpens: Boolean,
    formatActions: FormatSelectionActions,
) {
    val selectorFiles = book.selectorFiles(canDownload = readAlongOpens)
    val activeFile = resolveActiveTextFile(book, state.reading, state.selectedFileId, readAlongOpens, offline = false)
    if (selectorFiles.size >= 2 && activeFile != null) {
        FormatPickerSheet(
            files = selectorFiles,
            activeFileId = activeFile.id,
            reading = state.reading,
            onSelect = formatActions.onSelect,
            onDismiss = formatActions.onCloseSheet,
        )
    }
}

@Composable
internal fun FormatPickerSheet(
    files: List<BookFile>,
    activeFileId: FileId,
    reading: BookReading?,
    onSelect: (FileId) -> Unit,
    onDismiss: () -> Unit,
) {
    GripSheet(onDismissRequest = onDismiss) {
        FormatPickerSheetContent(files, activeFileId, reading, onSelect, onDismiss)
    }
}

@Composable
internal fun FormatPickerSheetContent(
    files: List<BookFile>,
    activeFileId: FileId,
    reading: BookReading?,
    onSelect: (FileId) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(FormatSheetTag)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(Res.string.format_sheet_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(Res.string.format_sheet_subtitle),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Column(
            modifier = Modifier.padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            files.forEach { file ->
                FormatOptionRow(
                    file = file,
                    isSelected = file.id == activeFileId,
                    reading = reading,
                    onClick = { onSelect(file.id) },
                )
            }
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SingleLineLabel(stringResource(Res.string.book_rating_close))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatOptionRow(
    file: BookFile,
    isSelected: Boolean,
    reading: BookReading?,
    onClick: () -> Unit,
) {
    val label = fileFullLabel(file)
    val primaryLabel = if (file.isPrimary) stringResource(Res.string.file_primary) else null
    val progressLabel = fileProgressText(reading?.files?.get(file.id))
    val details = listOfNotNull(
        file.sizeBytes?.let { sizeText(it) },
        file.narrationSeconds?.let { stringResource(Res.string.file_narration, durationText(it)) },
        progressLabel,
    ).joinToString(" · ")
    val spoken = listOfNotNull(label, primaryLabel, details).joinToString(", ")
    val ground = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface
    val border = if (isSelected) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = OptionMinHeight)
            .clip(MaterialTheme.shapes.medium)
            .background(ground),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = Color.Transparent,
            border = border,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.semantics { hideFromAccessibility() },
                        )
                        if (primaryLabel != null) {
                            Label(
                                text = primaryLabel,
                                modifier = Modifier.semantics { hideFromAccessibility() },
                                ground = MaterialTheme.colorScheme.primaryContainer,
                                ink = MaterialTheme.colorScheme.onPrimaryContainer,
                                small = true,
                            )
                        }
                    }
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { hideFromAccessibility() },
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        // Topmost sibling layer handles touch and TalkBack announcement while keeping wrapped text accessible.
        Box(
            modifier = Modifier
                .matchParentSize()
                .testTag(formatOptionTag(file.id))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription = spoken
                    selected = isSelected
                },
        )
    }
}
