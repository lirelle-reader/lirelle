package app.tfdn.lirelle.feature.book

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.FileReading
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.library.model.pagedKindOf
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.file_read_along
import app.tfdn.lirelle.feature.book.resources.format_progress_finished
import app.tfdn.lirelle.feature.book.resources.format_progress_not_started
import app.tfdn.lirelle.feature.book.resources.format_progress_page_percent
import app.tfdn.lirelle.feature.book.resources.format_progress_percent
import app.tfdn.lirelle.feature.book.resources.format_short_read_along
import org.jetbrains.compose.resources.stringResource

const val FormatPickerTag = "book-format-picker"
const val FormatSheetTag = "book-format-sheet"

/** The book's primary readable text or paged file, as chosen by `fileToRead`. */
internal fun primaryTextFile(book: BookDetail): BookFile? = book.readerFile ?: book.pagedFile

/**
 * Resolves the active readable text/paged file for the book page:
 * - Offline: always the primary text file (kept on device).
 * - Online with an explicit [selectedFileId]: that file if still present in [BookDetail.readableFiles].
 * - Online automatic: the most recently read file among [BookDetail.selectorFiles], falling back to the primary
 *   file (or plain EPUB fallback when [readAlongOpens] is false).
 */
internal fun resolveActiveTextFile(
    book: BookDetail,
    reading: BookReading?,
    selectedFileId: FileId?,
    readAlongOpens: Boolean,
    offline: Boolean,
): BookFile? {
    if (offline) return primaryTextFile(book)
    if (selectedFileId != null) {
        book.readableFiles
            .firstOrNull { it.id == selectedFileId && (!it.hasReadAlong || readAlongOpens) }
            ?.let { return it }
    }
    val eligible = book.selectorFiles(canDownload = readAlongOpens)
    reading?.mostRecentlyReadFile(eligible)?.let { return it }
    val fallback = book.readerFile(canDownload = readAlongOpens) ?: book.pagedFile
    return fallback?.takeIf { !it.hasReadAlong || readAlongOpens }
        ?: eligible.firstOrNull()
        ?: fallback
}

/**
 * Effective read status displayed in ReadingBlock for the active file:
 * - Primary file keeps the book's overall [BookDetail.readState].
 * - Secondary file reflects its own progress so an unopened secondary format on a finished book does not
 *   display "Read".
 */
internal fun effectiveReadState(
    book: BookDetail,
    activeFile: BookFile?,
    activeReading: BookReading?,
): ReadState? = when {
    activeFile == null || activeFile.id == primaryTextFile(book)?.id -> book.readState
    activeReading?.progressPercent == FullReadPercent -> ReadState.Read
    (activeReading?.progressPercent ?: 0) > 0 -> ReadState.Reading
    else -> null
}

/**
 * Whether [file] should show the "Read again / finished" state:
 * - Primary file follows the book's overall [ReadState.Read].
 * - Secondary file is considered finished only when its own progress reached 100%, so an unopened secondary
 *   format shows "Start" instead of "Read again" on a finished book.
 */
internal fun isFinishedForFile(book: BookDetail, file: BookFile, fileReading: BookReading?): Boolean =
    if (file.id == primaryTextFile(book)?.id) {
        book.readState == ReadState.Read
    } else {
        fileReading?.progressPercent == FullReadPercent
    }

private const val FullReadPercent = 100

/** Compact label shown inside the Option B pill under Read. */
@Composable
internal fun fileShortLabel(file: BookFile): String =
    if (file.hasReadAlong) stringResource(Res.string.format_short_read_along) else file.format

/** Full label shown in the Reading format sheet and the Files block. */
@Composable
internal fun fileFullLabel(file: BookFile): String =
    if (file.hasReadAlong) stringResource(Res.string.file_read_along, file.format) else file.format

/** Human-readable progress summary for a single file in the picker sheet or Files block. */
@Composable
internal fun fileProgressText(progress: FileReading?): String {
    val percent = progress?.progressPercent
    val page = progress?.page
    return when {
        percent == null -> stringResource(Res.string.format_progress_not_started)
        percent >= FullReadPercent -> stringResource(Res.string.format_progress_finished)
        page != null -> stringResource(Res.string.format_progress_page_percent, page, percent)
        else -> stringResource(Res.string.format_progress_percent, percent)
    }
}

internal fun formatPickerPart(book: BookDetail, state: BookUiState, links: BookLinks): FormatPickerPart {
    val readAlongOpens = links.download.readAlongOpens
    val activeFile = resolveActiveTextFile(book, state.reading, state.selectedFileId, readAlongOpens, state.offline)
    val selectorFiles = if (state.offline) emptyList() else book.selectorFiles(canDownload = readAlongOpens)
    return FormatPickerPart(activeFile, selectorFiles, links.formats.onOpenSheet)
}

internal fun activeReadingFor(book: BookDetail, state: BookUiState, links: BookLinks): BookReading? {
    val reading = state.reading ?: return null
    val activeFile = resolveActiveTextFile(
        book = book,
        reading = reading,
        selectedFileId = state.selectedFileId,
        readAlongOpens = links.download.readAlongOpens,
        offline = state.offline,
    ) ?: return reading
    return reading.forFile(activeFile.id)
}

internal fun openFileFromList(book: BookDetail, file: BookFile, state: BookUiState, links: BookLinks) {
    val selectorFiles = book.selectorFiles(canDownload = links.download.readAlongOpens)
    if (selectorFiles.any { it.id == file.id }) {
        links.formats.onSelect(file.id)
    }
    val fileReading = state.reading?.forFile(file.id)
    val fromStart = isFinishedForFile(book, file, fileReading)
    if (pagedKindOf(file.format) != null) {
        links.starts.onReadComic(book.id, fromStart, file.id)
    } else {
        links.starts.onRead(book.id, fromStart, file.id)
    }
}
