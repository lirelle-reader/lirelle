package app.tfdn.lirelle.feature.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.FileReading
import app.tfdn.lirelle.core.library.model.isReadableTextFormat
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.file_audio
import app.tfdn.lirelle.feature.book.resources.file_chapters
import app.tfdn.lirelle.feature.book.resources.file_count
import app.tfdn.lirelle.feature.book.resources.file_narration
import app.tfdn.lirelle.feature.book.resources.file_primary
import app.tfdn.lirelle.feature.book.resources.file_read_along
import app.tfdn.lirelle.feature.book.resources.format_active
import app.tfdn.lirelle.feature.book.resources.format_open_description
import app.tfdn.lirelle.feature.book.resources.section_files
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal fun fileRowTag(index: Int) = "book-file-$index"
internal fun fileProgressBarTag(fileId: FileId) = "book-file-bar-${fileId.value}"

/**
 * One row of the Files block: a file, or the audio files of one format taken together. An
 * audiobook often comes as dozens of tracks, which are of no interest one by one.
 */
internal const val PrimaryFileTag = "file-primary"
internal const val ActiveFileTag = "file-active"

private val FileRowMinHeight = 56.dp
private val FileBarHeight = 4.dp
private const val FilePercentMax = 100f

internal data class FileEntry(
    val kind: BookFileKind,
    val format: String,
    val fileCount: Int,
    val sizeBytes: Long?,
    val narrationSeconds: Long?,
    val chapterCount: Int?,
    val isPrimary: Boolean,
    val file: BookFile? = null,
) {
    val fileId: FileId? get() = file?.id
    val hasReadAlong: Boolean get() = kind == BookFileKind.ReadAlongEpub
    val isReadableText: Boolean get() = kind != BookFileKind.Audio && isReadableTextFormat(format)
}

private fun BookFile.toEntry() =
    FileEntry(kind, format, 1, sizeBytes, narrationSeconds, chapterCount, isPrimary, file = this)

/** The sum of the values that are known, or null when none is. */
private fun List<Long?>.sumOrNull(): Long? = filterNotNull().takeIf { it.isNotEmpty() }?.sum()

/**
 * The rows for [files]: the row of the primary file first, the others in the order of the server.
 * Several audio files of a format share the row of the first.
 */
internal fun fileEntries(files: List<BookFile>): List<FileEntry> {
    val audioByFormat = files.filter { it.kind == BookFileKind.Audio }.groupBy { it.format }
    return files.mapNotNull { file ->
        val group = audioByFormat[file.format].orEmpty()
        when {
            file.kind != BookFileKind.Audio || group.size == 1 -> file.toEntry()
            file !== group.first() -> null
            else -> FileEntry(
                kind = BookFileKind.Audio,
                format = file.format,
                fileCount = group.size,
                sizeBytes = group.map { it.sizeBytes }.sumOrNull(),
                narrationSeconds = group.map { it.narrationSeconds }.sumOrNull(),
                chapterCount = group.firstNotNullOfOrNull { it.chapterCount },
                isPrimary = group.any { it.isPrimary },
                file = null,
            )
        }
    }.sortedByDescending { it.isPrimary } // Stable: the other rows keep their order.
}

private fun FileEntry.openable(offline: Boolean, readAlongOpens: Boolean): BookFile? =
    file?.takeIf { !offline && isReadableText && (!hasReadAlong || readAlongOpens) }

@Composable
internal fun FilesBlock(
    book: BookDetail,
    reading: BookReading? = null,
    activeFileId: FileId? = null,
    showActiveBadge: Boolean = false,
    offline: Boolean = false,
    readAlongOpens: Boolean = true,
    onOpenFile: ((BookFile) -> Unit)? = null,
) {
    if (book.files.isEmpty()) return
    val showProgress = !offline && reading?.files?.isNotEmpty() == true
    Section(Res.string.section_files, tag = "book-files") {
        fileEntries(book.files).forEachIndexed { index, entry ->
            val openable = entry.openable(offline, readAlongOpens)
            val fileReading = openable?.let { reading?.files?.get(it.id) }
            val openAction: (() -> Unit)? = if (openable != null && onOpenFile != null) {
                { onOpenFile(openable) }
            } else {
                null
            }
            FileRow(
                file = entry,
                modifier = Modifier.testTag(fileRowTag(index)),
                fileReading = fileReading,
                showProgress = showProgress && entry.isReadableText,
                isActive = showActiveBadge && entry.fileId == activeFileId && entry.fileId != null,
                onClick = openAction,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileRow(
    file: FileEntry,
    modifier: Modifier = Modifier,
    fileReading: FileReading? = null,
    showProgress: Boolean = false,
    isActive: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val kind = when (file.kind) {
        BookFileKind.ReadAlongEpub -> stringResource(Res.string.file_read_along, file.format)
        BookFileKind.Audio -> stringResource(Res.string.file_audio, file.format)
        BookFileKind.Text -> file.format
    }
    val progressLabel = if (showProgress) fileProgressText(fileReading) else null
    val facts = listOfNotNull(
        file.fileCount.takeIf { it > 1 }?.let { pluralStringResource(Res.plurals.file_count, it, it) },
        file.sizeBytes?.let { sizeText(it) },
        file.narrationSeconds?.let { stringResource(Res.string.file_narration, durationText(it)) },
        file.chapterCount?.let { pluralStringResource(Res.plurals.file_chapters, it, it) },
        progressLabel,
    )
    if (onClick == null) {
        FileRowContent(kind, file, facts, isActive, fileReading, showChevron = false, hideText = false, modifier)
        return
    }
    val primaryLabel = if (file.isPrimary) stringResource(Res.string.file_primary) else null
    val activeLabel = if (isActive && !file.isPrimary) stringResource(Res.string.format_active) else null
    val spoken = (listOfNotNull(kind, primaryLabel, activeLabel) + facts).joinToString(", ")
    val openLabel = stringResource(Res.string.format_open_description)
    val ground = if (isActive) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f) else Color.Transparent
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = FileRowMinHeight)
            .clip(MaterialTheme.shapes.medium)
            .background(ground),
        contentAlignment = Alignment.CenterStart,
    ) {
        FileRowContent(
            kind = kind,
            file = file,
            facts = facts,
            isActive = isActive,
            fileReading = fileReading,
            showChevron = true,
            hideText = true,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
        // Sibling overlay layer mirrors EditionsBlock: wraps cleanly at large font sizes and gives one TalkBack node.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(onClickLabel = openLabel, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = spoken },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileRowContent(
    kind: String,
    file: FileEntry,
    facts: List<String>,
    isActive: Boolean,
    fileReading: FileReading?,
    showChevron: Boolean,
    hideText: Boolean,
    modifier: Modifier = Modifier,
) {
    val textModifier = if (hideText) Modifier.semantics { hideFromAccessibility() } else Modifier
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(kind, modifier = textModifier, style = MaterialTheme.typography.bodyLarge)
                if (file.isPrimary) {
                    Label(
                        text = stringResource(Res.string.file_primary),
                        modifier = textModifier.testTag(PrimaryFileTag),
                        ground = MaterialTheme.colorScheme.primaryContainer,
                        ink = MaterialTheme.colorScheme.onPrimaryContainer,
                        small = true,
                    )
                }
                if (isActive && !file.isPrimary) {
                    Label(
                        text = stringResource(Res.string.format_active),
                        modifier = textModifier.testTag(ActiveFileTag),
                        ground = MaterialTheme.colorScheme.primary,
                        ink = MaterialTheme.colorScheme.onPrimary,
                        small = true,
                    )
                }
            }
            if (facts.isNotEmpty()) {
                Text(
                    text = facts.joinToString(" · "),
                    modifier = textModifier,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val percent = fileReading?.progressPercent
            val fileId = file.fileId
            if (percent != null && percent in 1..99 && fileId != null) {
                LinearProgressIndicator(
                    progress = { percent / FilePercentMax },
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .fillMaxWidth()
                        .height(FileBarHeight)
                        .clearAndSetSemantics { testTag = fileProgressBarTag(fileId) },
                    drawStopIndicator = {},
                )
            }
        }
        if (showChevron) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}
