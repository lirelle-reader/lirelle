package app.tfdn.lirelle.feature.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.ids.AuthorId
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.SeriesId
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookReading
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.library.model.ReadState
import app.tfdn.lirelle.core.library.model.StoryGuideFilter
import app.tfdn.lirelle.core.library.model.pagedKindOf
import app.tfdn.lirelle.core.ui.CawpileModal
import app.tfdn.lirelle.core.ui.DetailScaffold
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.resources.cawpile_removed_snackbar
import app.tfdn.lirelle.core.ui.resources.cawpile_undo
import app.tfdn.lirelle.core.ui.Loadable
import app.tfdn.lirelle.core.ui.LoadableContent
import app.tfdn.lirelle.core.ui.NoNetworkState
import app.tfdn.lirelle.core.ui.NotificationsQuestion
import app.tfdn.lirelle.core.ui.OnShown
import app.tfdn.lirelle.core.ui.ServerFailureBar
import app.tfdn.lirelle.core.ui.isNoNetwork
import app.tfdn.lirelle.core.ui.journal.JournalEditorModal
import app.tfdn.lirelle.core.ui.storyguide.StoryGuideModal
import app.tfdn.lirelle.feature.book.download.BookDownloadUiState
import app.tfdn.lirelle.feature.book.download.BookDownloadViewModel
import app.tfdn.lirelle.feature.book.download.DownloadActions
import app.tfdn.lirelle.feature.book.download.FormatsSheet
import app.tfdn.lirelle.feature.book.journal.BookJournalModal
import app.tfdn.lirelle.feature.book.journal.BookJournalModalActions
import app.tfdn.lirelle.feature.book.journal.BookJournalPart
import app.tfdn.lirelle.feature.book.journal.BookJournalViewModel
import app.tfdn.lirelle.feature.book.journal.JournalActions
import app.tfdn.lirelle.feature.book.journal.JournalBlock
import app.tfdn.lirelle.feature.book.journal.JournalEditorActions
import app.tfdn.lirelle.feature.book.journal.JournalTrashActions
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.download_in_use
import app.tfdn.lirelle.feature.book.resources.reading_device_note
import app.tfdn.lirelle.feature.book.resources.reading_offline_note
import app.tfdn.lirelle.feature.book.resources.reading_server_note
import app.tfdn.lirelle.feature.book.resources.section_in_series
import app.tfdn.lirelle.feature.book.resources.section_same_author
import app.tfdn.lirelle.feature.book.resources.section_similar
import app.tfdn.lirelle.feature.book.sessions.BookSessionsModal
import app.tfdn.lirelle.feature.book.sessions.BookSessionsPart
import app.tfdn.lirelle.feature.book.sessions.BookSessionsViewModel
import app.tfdn.lirelle.feature.book.watch.WatchBookAction
import app.tfdn.lirelle.feature.book.watch.WatchBookPart
import app.tfdn.lirelle.feature.book.watch.WatchBookViewModel
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import dev.zacsweers.metrox.viewmodel.metroViewModel

const val RefreshIndicatorTag = "book-refresh-indicator"

private val BlockSpacing = 24.dp
private val PagePadding = 16.dp
private val SideColumnMaxWidth = 360.dp

/** Under the bar, whose back button already has room around its arrow. */
private val OneColumnTopPadding = 4.dp
private val CompactCoverWidth = 120.dp
private val MediumCoverWidth = 160.dp

/** Actions for editing the book's personal rating and optional CAWPILE scores from the book page. */
@Suppress("LongParameterList")
class BookRatingActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onRate: (Float?) -> Unit = {},
    val onOpenCawpile: () -> Unit = {},
    val onCloseCawpile: () -> Unit = {},
    val onSaveCawpile: (CawpileVariant, CawpileScores) -> Unit = { _, _ -> },
    val onRemoveCawpile: () -> Unit = {},
    val onMatchCawpile: () -> Unit = {},
    val onUndoRemoveCawpile: () -> Unit = {},
    val onRemovedCawpileUndoShown: () -> Unit = {},
)

/**
 * Where the links of the page lead, the downloads of its book, and what its source offers.
 *
 * @property onOpenAuthor null when the source has no author pages: the names open nothing.
 * @property offers what the source can do: a block or a fact it cannot give is left out (spec 2c).
 */
internal class BookReadingLinks(
    val onOpenRating: () -> Unit = {},
    val onOpenCawpile: () -> Unit = {},
    val onOpenSessions: () -> Unit = {},
    val onOpenStoryGuide: () -> Unit = {},
)

internal class FormatSelectionActions(
    val onOpenSheet: () -> Unit = {},
    val onCloseSheet: () -> Unit = {},
    val onSelect: (FileId) -> Unit = {},
)

@Suppress("LongParameterList")
internal class BookLinks(
    val onOpenBook: (BookId) -> Unit,
    val onOpenAuthor: ((AuthorId) -> Unit)?,
    val onOpenGenre: (String) -> Unit,
    val starts: BookStarts,
    val download: DownloadPart = DownloadPart(),
    val onOpenSeries: (SeriesId) -> Unit = {},
    val reading: BookReadingLinks = BookReadingLinks(),
    val journal: BookJournalPart = BookJournalPart(),
    val watch: WatchBookPart = WatchBookPart(),
    val formats: FormatSelectionActions = FormatSelectionActions(),
    val offers: SourceCapabilities = SourceCapabilities.Everything,
)

/**
 * The page of a book.
 *
 * @param onOpenGenre opens the books of a genre, given its name.
 * @param onOpenSeries opens the page of the series of the book, given its id.
 * @param onRead opens the reader on the book: where it was left, or from its start when a finished
 *   book is read again.
 * @param onListen loads the book in the player, plays it and opens the player: where it was left, or
 *   from its start when a finished listening is done again.
 * @param onNarrate opens the reader on a book whose only narration is inside its read-along EPUB, narrating it
 *   from where it opens.
 * @param onOpenDownloads opens the downloaded books, from the page of a book that cannot be loaded for lack
 *   of a network.
 * @param downloads the downloads of the book: its tile, the line under it and the formats sheet.
 * @param onReadComic opens the comics reader on a book that is a comic, as [onRead] opens the reader.
 */
@Composable
fun BookScreen(
    bookId: BookId,
    onBack: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenAuthor: (AuthorId) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenSeries: (SeriesId) -> Unit,
    onRead: (bookId: BookId, fromStart: Boolean, fileId: FileId?) -> Unit,
    onListen: (bookId: BookId, fromStart: Boolean) -> Unit,
    onNarrate: (bookId: BookId) -> Unit,
    modifier: Modifier = Modifier,
    onOpenDownloads: () -> Unit = {},
    onReadComic: (bookId: BookId, fromStart: Boolean, fileId: FileId?) -> Unit = { _, _, _ -> },
    // The factories take the id's text: an assisted parameter cannot be a value class.
    viewModel: BookViewModel = assistedMetroViewModel<BookViewModel, BookViewModel.Factory>(
        key = "book-$bookId",
    ) { create(bookId.value) },
    downloads: BookDownloadViewModel = assistedMetroViewModel<BookDownloadViewModel, BookDownloadViewModel.Factory>(
        key = "book-download-$bookId",
    ) { create(bookId.value) },
    journal: BookJournalViewModel = assistedMetroViewModel<BookJournalViewModel, BookJournalViewModel.Factory>(
        key = "book-journal-$bookId",
    ) { create(bookId.value) },
    sessions: BookSessionsViewModel = assistedMetroViewModel<BookSessionsViewModel, BookSessionsViewModel.Factory>(
        key = "book-sessions-$bookId",
    ) { create(bookId.value) },
    watch: WatchBookViewModel = metroViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val download by downloads.state.collectAsStateWithLifecycle()
    val journalState by journal.state.collectAsStateWithLifecycle()
    val sessionsState by sessions.state.collectAsStateWithLifecycle()
    val watchConnection by watch.connectionState.collectAsStateWithLifecycle()
    val watchBooks by watch.booksOnWatch.collectAsStateWithLifecycle()
    val watchTransfers by watch.activeTransfers.collectAsStateWithLifecycle()
    val watchSending by watch.sendingBooks.collectAsStateWithLifecycle()
    val watchErrors by watch.sendErrors.collectAsStateWithLifecycle()
    OnShown(
        {
            viewModel.onShown()
            if (!state.offline) journal.onShown()
        },
        {
            viewModel.onHidden()
            journal.onHidden()
        },
    )
    // The formats of the book shown are what can be asked; a download asked keeps the page with the server's reading.
    val book = (state.book as? Loadable.Ready)?.value
    val reading = state.reading.takeUnless { state.offline }
    val listening = (state.listening as? Loadable.Ready)?.value
    val readAlongOpens = download.allowed || download.keepsText
    val activeFile = book?.let {
        resolveActiveTextFile(it, reading, state.selectedFileId, readAlongOpens, state.offline)
    }
    val primaryFile = book?.let(::primaryTextFile)
    val primaryFormatNotice = primaryFile?.format?.takeIf {
        !state.offline && activeFile != null && activeFile.id != primaryFile.id
    }
    LaunchedEffect(book, reading, primaryFormatNotice) {
        book?.let { downloads.show(it, reading, primaryFormatNotice) }
    }
    LaunchedEffect(state.offline) { if (!state.offline) journal.loadIfNeeded() }
    NotificationsQuestion(download.askNotifications, downloads::notificationsHandled)
    BookContent(
        state = state,
        onBack = onBack,
        onRetry = viewModel::load,
        onRefresh = {
            viewModel.refresh()
            journal.refresh()
            sessions.refresh()
        },
        onOpenBook = onOpenBook,
        onOpenAuthor = onOpenAuthor,
        onOpenGenre = onOpenGenre,
        onRead = onRead,
        onListen = onListen,
        onNarrate = onNarrate,
        modifier = modifier,
        download = download,
        downloadActions = DownloadActions(
            onTile = downloads::onTile,
            onLineAction = downloads::onLineAction,
            onCloseSheet = downloads::closeSheet,
            onApply = downloads::apply,
            onInUseShown = downloads::inUseShown,
        ),
        onOpenDownloads = onOpenDownloads,
        onOpenSeries = onOpenSeries,
        onReadComic = onReadComic,
        ratingActions = BookRatingActions(
            onOpen = viewModel::openRating,
            onClose = viewModel::closeRating,
            onRate = viewModel::setRating,
            onOpenCawpile = viewModel::openCawpile,
            onCloseCawpile = viewModel::closeCawpile,
            onSaveCawpile = viewModel::saveCawpile,
            onRemoveCawpile = viewModel::removeCawpile,
            onMatchCawpile = viewModel::matchCawpile,
            onUndoRemoveCawpile = viewModel::undoRemoveCawpile,
            onRemovedCawpileUndoShown = viewModel::onRemovedCawpileUndoShown,
        ),
        journal = BookJournalPart(
            state = journalState,
            block = JournalActions(
                onOpenAll = journal::openSheet,
                onWrite = { journal.openCreateEditor(reading, listening) },
                onRetry = journal::refresh,
            ),
            modal = BookJournalModalActions(
                onClose = journal::closeSheet,
                onSelectFilter = journal::selectFilter,
                onWrite = { journal.openCreateEditor(reading, listening) },
                onEdit = journal::openEditEditor,
                onRetry = journal::refresh,
                trash = JournalTrashActions(
                    onTrash = journal::trash,
                    onRestore = journal::restore,
                    onRequestPurge = journal::requestPurge,
                    onDismissPurge = journal::dismissPurge,
                    onConfirmPurge = journal::confirmPurge,
                    onUndoShown = journal::undoShown,
                ),
            ),
            editor = JournalEditorActions(
                onBodyChange = journal::updateEditorBody,
                onQuoteChange = journal::updateEditorQuote,
                onToggleQuote = journal::toggleQuoteExpanded,
                onSave = journal::saveEditor,
                onDismiss = journal::closeEditor,
            ),
        ),
        sessions = BookSessionsPart(
            state = sessionsState,
            onOpen = sessions::open,
            onClose = sessions::close,
            onRetry = sessions::retry,
            onLoadMore = sessions::loadMore,
            onSelectMedia = sessions::selectMediaFilter,
            onSelectScope = sessions::selectReadScope,
        ),
        watch = WatchBookPart(
            connection = watchConnection,
            onWatch = watchBooks.any { it.bookId == bookId.value },
            transfer = watchTransfers[bookId],
            sending = bookId in watchSending,
            sendError = watchErrors[bookId],
            onSend = watch::send,
            onCancel = watch::cancel,
            onRemove = watch::remove,
        ),
        capabilities = viewModel.capabilities,
        onOpenFormatSheet = viewModel::openFormatSheet,
        onCloseFormatSheet = viewModel::closeFormatSheet,
        onSelectFormat = viewModel::selectFormat,
    )
}

/**
 * @param onRetry loads the page again from nothing, after it failed to load.
 * @param onRefresh reloads the page while it stays on screen: pulled down, or retried from the bar
 *   of a refresh that failed.
 * @param download the downloads of the book; a deletion refused because the book is in use is said in a
 *   snackbar, and the formats sheet opens over the page.
 * @param onOpenDownloads opens the downloaded books, from the "No network" state of a book that is not one.
 * @param onOpenSeries opens the page of the series of the book, given its id.
 * @param onReadComic opens the comics reader on a book that is a comic, where it was left or from its start.
 * @param capabilities what the source offers: without ratings no stars, without genres no genre chips, without
 *   authors names that open nothing, without reading sessions no time read nor sessions (spec 2c).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookContent(
    state: BookUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenAuthor: (AuthorId) -> Unit,
    onOpenGenre: (String) -> Unit,
    onRead: (bookId: BookId, fromStart: Boolean, fileId: FileId?) -> Unit,
    onListen: (bookId: BookId, fromStart: Boolean) -> Unit,
    onNarrate: (bookId: BookId) -> Unit,
    modifier: Modifier = Modifier,
    download: BookDownloadUiState = BookDownloadUiState(),
    downloadActions: DownloadActions = DownloadActions(),
    onOpenDownloads: () -> Unit = {},
    onOpenSeries: (SeriesId) -> Unit = {},
    onReadComic: (bookId: BookId, fromStart: Boolean, fileId: FileId?) -> Unit = { _, _, _ -> },
    ratingActions: BookRatingActions = BookRatingActions(),
    journal: BookJournalPart = BookJournalPart(),
    sessions: BookSessionsPart = BookSessionsPart(),
    watch: WatchBookPart = WatchBookPart(),
    capabilities: SourceCapabilities = SourceCapabilities.Everything,
    onOpenFormatSheet: () -> Unit = {},
    onCloseFormatSheet: () -> Unit = {},
    onSelectFormat: (FileId) -> Unit = {},
) {
    var storyGuideOpen by rememberSaveable { mutableStateOf(false) }
    val gone = state.offline && !state.noNetwork && !state.serverFailed
    val part = DownloadPart(download, downloadActions, kept = state.keptFormats.takeIf { state.offline }, gone)
    val starts = BookStarts(onRead, onListen, onNarrate, onReadComic)
    val formats = FormatSelectionActions(onOpenFormatSheet, onCloseFormatSheet, onSelectFormat)
    val links = BookLinks(
        onOpenBook = onOpenBook,
        onOpenAuthor = onOpenAuthor.takeIf { capabilities.authors },
        onOpenGenre = onOpenGenre,
        starts = starts,
        download = part,
        onOpenSeries = onOpenSeries,
        reading = BookReadingLinks(
            onOpenRating = ratingActions.onOpen,
            onOpenCawpile = ratingActions.onOpenCawpile,
            onOpenSessions = sessions.onOpen,
            onOpenStoryGuide = { storyGuideOpen = true },
        ),
        journal = journal,
        watch = watch,
        formats = formats,
        offers = capabilities,
    )
    val snackbars = remember { SnackbarHostState() }
    val inUse = stringResource(Res.string.download_in_use)
    val cawpileRemovedText = stringResource(UiRes.string.cawpile_removed_snackbar)
    val cawpileUndoText = stringResource(UiRes.string.cawpile_undo)
    LaunchedEffect(download.inUse) {
        if (download.inUse) {
            snackbars.showSnackbar(inUse)
            downloadActions.onInUseShown()
        }
    }
    LaunchedEffect(state.removedCawpileForUndo) {
        if (state.removedCawpileForUndo != null) {
            val result = snackbars.showSnackbar(
                message = cawpileRemovedText,
                actionLabel = cawpileUndoText,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                ratingActions.onUndoRemoveCawpile()
            } else {
                ratingActions.onRemovedCawpileUndoShown()
            }
        }
    }
    // No title in the bar: it is in the page itself, where it can wrap.
    DetailScaffold(title = null, onBack = onBack, modifier = modifier, compactBar = true) {
        // Around the scrolling columns, which pass it the pull they have no use for.
        Refreshable(state, onRefresh) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f)) {
                    BookPage(state, links, onRetry, onOpenDownloads)
                    SnackbarHost(snackbars, modifier = Modifier.align(Alignment.BottomCenter))
                }
                state.refreshError?.let { error -> ServerFailureBar(error, onRetry = onRefresh) }
            }
        }
    }
    BookModals(
        state = state,
        download = download,
        downloadActions = downloadActions,
        ratingActions = ratingActions,
        storyGuideOpen = storyGuideOpen,
        onCloseStoryGuide = { storyGuideOpen = false },
        journal = journal,
        sessions = sessions,
        readAlongOpens = part.readAlongOpens,
        formatActions = formats,
    )
}

@Suppress("LongParameterList")
@Composable
private fun BookModals(
    state: BookUiState,
    download: BookDownloadUiState,
    downloadActions: DownloadActions,
    ratingActions: BookRatingActions,
    storyGuideOpen: Boolean,
    onCloseStoryGuide: () -> Unit,
    journal: BookJournalPart,
    sessions: BookSessionsPart,
    readAlongOpens: Boolean,
    formatActions: FormatSelectionActions,
) {
    val sheet = download.sheet
    val book = (state.book as? Loadable.Ready)?.value
    if (sheet != null && book != null) {
        FormatsSheet(book.title, sheet, onDismiss = downloadActions.onCloseSheet, onApply = downloadActions.onApply)
    }
    if (book == null || state.offline) return
    if (state.formatSheetOpen) {
        FormatPickerModal(book, state, readAlongOpens, formatActions)
    }
    if (state.ratingSheetOpen) {
        BookRatingModal(
            title = book.title,
            rating = book.rating,
            halfStars = book.halfStarRatings,
            saving = state.ratingSaving,
            error = state.ratingError,
            onRate = ratingActions.onRate,
            onDismiss = ratingActions.onClose,
        )
    }
    if (state.cawpileSheetOpen) {
        CawpileModal(
            bookTitle = book.title,
            saved = book.cawpile,
            currentStars = book.rating,
            halfStars = book.cawpileHalfStars,
            saving = state.cawpileSaving,
            error = state.cawpileError,
            onSave = ratingActions.onSaveCawpile,
            onRemove = ratingActions.onRemoveCawpile,
            onMatch = ratingActions.onMatchCawpile,
            onDismiss = ratingActions.onCloseCawpile,
        )
    }
    if (journal.state.sheetOpen) {
        BookJournalModal(bookTitle = book.title, state = journal.state, actions = journal.modal)
    }
    if (sessions.state.sheetOpen) {
        BookSessionsModal(bookTitle = book.title, part = sessions)
    }
    val storyGuide = state.storyGuide
    if (storyGuideOpen && storyGuide != null) {
        val cutoff = StoryGuideFilter.cutoffFromBookProgress(
            guide = storyGuide,
            finished = book.readState == ReadState.Read,
            percentage = state.reading?.progressPercent?.toDouble(),
            cfi = null,
        )
        StoryGuideModal(
            bookTitle = book.title,
            guide = StoryGuideFilter.scope(storyGuide, cutoff),
            progressPercent = state.reading?.progressPercent,
            onDismiss = onCloseStoryGuide,
        )
    }
    journal.state.editor?.let { editor ->
        JournalEditorModal(
            state = editor,
            onBodyChange = journal.editor.onBodyChange,
            onQuoteChange = journal.editor.onQuoteChange,
            onToggleQuote = journal.editor.onToggleQuote,
            onSave = journal.editor.onSave,
            onDismiss = journal.editor.onDismiss,
        )
    }
}

/**
 * The page pulled down to be refreshed, with the indicator of the pull.
 *
 * A page built from what the device keeps has nothing to refresh: it is not pulled, and has no indicator at
 * all. There, a refresh fails at once, and an indicator hidden as soon as it is shown can stay half drawn at
 * the top of the page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Refreshable(state: BookUiState, onRefresh: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    if (state.offline) {
        Box(content = content)
        return
    }
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        state = pull,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pull,
                isRefreshing = state.refreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .testTag(RefreshIndicatorTag),
            )
        },
        content = content,
    )
}

/** The page, or what takes its place: without a network, the way to the downloaded books and not an error. */
@Composable
private fun BookPage(state: BookUiState, links: BookLinks, onRetry: () -> Unit, onOpenDownloads: () -> Unit) {
    val failure = (state.book as? Loadable.Failed)?.error
    if (failure?.isNoNetwork == true) {
        NoNetworkState(onRetry = onRetry, onOpenDownloads = onOpenDownloads)
        return
    }
    LoadableContent(state = state.book, onRetry = onRetry) { book ->
        if (LocalWindowWidthClass.current == WindowWidthClass.Expanded) {
            TwoColumns(book, state, links)
        } else {
            OneColumn(book, state, links)
        }
    }
}

/** As tall as the page even when its blocks are not, so that it can be pulled down from anywhere. */
@Composable
private fun OneColumn(book: BookDetail, state: BookUiState, links: BookLinks) {
    val isCompact = LocalWindowWidthClass.current == WindowWidthClass.Compact
    val formatPicker = formatPickerPart(book, state, links)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = PagePadding, top = OneColumnTopPadding, end = PagePadding, bottom = PagePadding),
        verticalArrangement = Arrangement.spacedBy(BlockSpacing),
    ) {
        if (state.offline) OfflineChip(state.noNetwork, state.serverFailed)
        HeaderBlock(
            book = book,
            onOpenAuthor = links.onOpenAuthor,
            sideCoverWidth = if (isCompact) CompactCoverWidth else MediumCoverWidth,
        )
        ActionsBlock(book, state.reading, state.listening, links.starts, links.download, formatPicker)
        WatchBookAction(book = book, watch = links.watch)
        FactsBlock(
            book = book,
            ratings = links.offers.ratings,
            onEditRating = links.reading.onOpenRating
                .takeIf { !state.offline && book.canRate && links.offers.ratings },
            showCawpile = !state.offline && book.cawpileEnabled && links.offers.ratings,
            onEditCawpile = links.reading.onOpenCawpile
                .takeIf { !state.offline && book.cawpileEnabled && book.canRate && links.offers.ratings },
        )
        // What only the server knows is not on a page built without it.
        if (!state.offline) EditionsBlock(book, links.onOpenBook)
        LowerBlocks(book, state, links)
    }
}

/**
 * The cover, title, actions and facts stay on the left; the rest scrolls on the right.
 * The left column is never wider than [SideColumnMaxWidth]; the right one takes what is left.
 * Both are as tall as the page even when their blocks are not, so that either can be pulled down.
 */
@Composable
private fun TwoColumns(book: BookDetail, state: BookUiState, links: BookLinks) {
    val formatPicker = formatPickerPart(book, state, links)
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(BlockSpacing)) {
        Column(
            modifier = Modifier
                .widthIn(max = SideColumnMaxWidth)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(PagePadding),
            verticalArrangement = Arrangement.spacedBy(BlockSpacing),
        ) {
            if (state.offline) OfflineChip(state.noNetwork, state.serverFailed)
            HeaderBlock(book, links.onOpenAuthor)
            ActionsBlock(book, state.reading, state.listening, links.starts, links.download, formatPicker)
        WatchBookAction(book = book, watch = links.watch)
            FactsBlock(
                book = book,
                ratings = links.offers.ratings,
                onEditRating = links.reading.onOpenRating
                    .takeIf { !state.offline && book.canRate && links.offers.ratings },
                showCawpile = !state.offline && book.cawpileEnabled && links.offers.ratings,
                onEditCawpile = links.reading.onOpenCawpile
                    .takeIf { !state.offline && book.cawpileEnabled && book.canRate && links.offers.ratings },
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(PagePadding),
            verticalArrangement = Arrangement.spacedBy(BlockSpacing),
        ) {
            if (!state.offline) EditionsBlock(book, links.onOpenBook, columns = 2)
            LowerBlocks(book, state, links)
        }
    }
}

@Composable
private fun LowerBlocks(book: BookDetail, state: BookUiState, links: BookLinks) {
    // The device's position: sent when the network is back, unless the book is gone from the server.
    val positionNote = when {
        !state.offline -> null
        state.noNetwork -> Res.string.reading_offline_note
        state.serverFailed -> Res.string.reading_server_note
        else -> Res.string.reading_device_note
    }
    val activeReading = activeReadingFor(book, state, links)
    val formatPicker = formatPickerPart(book, state, links)
    ReadingBlock(
        book = book,
        reading = activeReading,
        positionNote = positionNote,
        sessions = links.offers.readingSessions,
        readState = effectiveReadState(book, formatPicker.activeFile, activeReading),
        onOpenSessions = links.reading.onOpenSessions.takeIf { !state.offline && links.offers.bookSessionHistory },
        onOpenStoryGuide = links.reading.onOpenStoryGuide.takeIf { !state.offline && state.storyGuide != null },
    )
    if (!state.offline) {
        JournalBlock(
            state = links.journal.state,
            actions = links.journal.block,
        )
    }
    AboutBlock(book, links.onOpenGenre, genres = links.offers.genres)
    FilesBlock(
        book = book,
        reading = state.reading,
        activeFileId = formatPicker.activeFile?.id,
        showActiveBadge = formatPicker.shown,
        offline = state.offline,
        readAlongOpens = links.download.readAlongOpens,
        onOpenFile = { file -> openFileFromList(book, file, state, links) },
    )
    DetailsBlock(book)
    // What only the server knows is not on a page built without it.
    if (state.offline) return
    // A series the server gives without an id has no page to open.
    val seriesId = book.series?.id
    RelatedBlock(
        title = Res.string.section_in_series,
        tag = "book-in-series",
        books = state.related.inSeries,
        onOpenBook = links.onOpenBook,
        showSeriesIndex = true,
        onOpenAll = seriesId?.let { id -> { links.onOpenSeries(id) } },
    )
    RelatedBlock(Res.string.section_same_author, "book-same-author", state.related.sameAuthor, links.onOpenBook)
    RelatedBlock(Res.string.section_similar, "book-similar", state.related.similar, links.onOpenBook)
}
