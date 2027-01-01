package app.tfdn.lirelle.feature.reader

import androidx.lifecycle.ViewModel
import app.tfdn.lirelle.core.downloads.DeviceCopyControl
import app.tfdn.lirelle.core.downloads.DeviceCopySources
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.BookJournalRepository
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.NoOpNotebookRepository
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.ReaderRepository
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.library.ReadingChanges
import app.tfdn.lirelle.core.library.SourceCapabilities
import app.tfdn.lirelle.core.library.TtsRepository
import app.tfdn.lirelle.core.library.net.DeviceNetwork
import app.tfdn.lirelle.core.library.net.NetworkState
import app.tfdn.lirelle.core.reader.marks.Marks
import app.tfdn.lirelle.core.reader.settings.ReaderSettingsStore
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.feature.reader.bridge.PageNoteLabels
import app.tfdn.lirelle.feature.reader.narration.Following
import app.tfdn.lirelle.feature.reader.narration.NarrationPart
import app.tfdn.lirelle.feature.reader.narration.NarrationServices
import app.tfdn.lirelle.feature.reader.narration.PlayerNarrationActions
import app.tfdn.lirelle.feature.reader.narration.ReaderNarrationActions
import app.tfdn.lirelle.feature.reader.text.TextActions
import app.tfdn.lirelle.feature.player.tts.TtsPlaybackControls
import app.tfdn.lirelle.feature.reader.tts.ReaderTtsActions
import app.tfdn.lirelle.feature.reader.tts.ReaderTtsPart
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** The view model's scope, made before it so that its parts can be given it. */
private fun mainScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** What a reader is made of besides its book, injected together. */
@Suppress("LongParameterList") // DI dependency bundle for Reader.
class ReaderServices internal constructor(
    internal val opener: BookOpener,
    internal val sessions: ReadingSessionFactory,
    internal val repository: ReaderRepository,
    internal val library: LibraryRepository,
    internal val settings: ReaderSettingsStore,
    internal val changes: ReadingChanges,
    internal val marks: Marks,
    internal val textActions: TextActions,
    internal val narration: NarrationServices,
    internal val device: DeviceCopySources,
    internal val journal: BookJournalRepository,
    internal val network: StateFlow<NetworkState>,
    internal val ttsRepository: TtsRepository,
    internal val ttsController: TtsPlaybackControls?,
    internal val notebook: NotebookRepository = NoOpNotebookRepository,
) {
    @Inject
    constructor(
        opener: BookOpener,
        sessions: ReadingSessionFactory,
        repository: ReaderRepository,
        library: LibraryRepository,
        settings: ReaderSettingsStore,
        changes: ReadingChanges,
        marks: Marks,
        textActions: TextActions,
        narration: NarrationServices,
        device: DeviceCopySources,
        journal: BookJournalRepository,
        deviceNetwork: DeviceNetwork,
        ttsRepository: TtsRepository,
        ttsController: TtsPlaybackControls,
        notebook: NotebookRepository,
    ) : this(
        opener,
        sessions,
        repository,
        library,
        settings,
        changes,
        marks,
        textActions,
        narration,
        device,
        journal,
        deviceNetwork.state,
        ttsRepository,
        ttsController,
        notebook,
    )
}

/**
 * The parts of the reader, wired together. [scope] is the view model's; [lasting] outlives it. [capabilities]
 * are what the profile's source can do (spec 2c).
 * With [fromStart] the book opens at its beginning, not at its position; with [narrate] its narration
 * starts from the page shown, unless it is already loaded.
 */
internal class Reader(
    bookId: BookId,
    fromStart: Boolean,
    narrate: Boolean,
    val scope: CoroutineScope,
    services: ReaderServices,
    lasting: CoroutineScope,
    capabilities: SourceCapabilities,
    fileId: FileId? = null,
) {
    val core = ReaderCore(bookId, scope, capabilities)
    private val appearance = Appearance(core, services.settings, lasting)
    private val device = DeviceCopyControl(services.device, scope).apply { show(bookId) }
    private val opening = Opening(
        core,
        services.opener,
        services.sessions,
        services.library,
        appearance.loaded,
        fromStart,
        fileId = fileId,
        onOpenedFile = { isPrimary -> device.show(if (isPrimary) bookId else null) },
    )
    val endOfBook = EndOfBook(core, services.repository, services.changes, device)
    val navigation = Navigation(core)

    val search = SearchPart(core)
    private val notes = NotesPart(core)
    val journal = ReaderJournalPart(core, services.journal, services.network, services.changes)
    val marks = MarksPart(
        core,
        services.marks,
        services.textActions,
        appearance,
        lasting,
        search::searchFor,
        journal::openFromSelection,
    )
    val chrome = Chrome(core, appearance, opening, marks)
    val prompts = Prompts(core)
    val tts = ReaderTtsPart(core, services.ttsController, services.ttsRepository, services.network) {
        marks.selection.onBack()
    }
    val host = HostEvents(core, appearance, opening, endOfBook, navigation, marks, search, notes, journal, tts)
    // A source without read-along narrates nothing, even asked to by an old link (spec 2c).
    val narration = NarrationPart(
        core,
        services.narration,
        endOfBook,
        { marks.selection.onBack() },
        narrate && capabilities.readAlong,
    )

    init {
        core.driver.listener = PageEvents(core, appearance, opening, endOfBook, marks, search, notes, narration, tts)
        core.onNavigated = {
            narration.onNavigated()
            narration.forgetStarts()
            tts.onUserMove()
        }
        // While away the page may have missed a move to follow (a touch whose end it was never told held it): it is
        // told the sentence again, to go there at once.
        core.onFront = {
            if (core.current.narration.following == Following.On) narration.follow()
            refreshAnnotationColorNames(services.notebook)
        }
        appearance.start()
        marks.start()
        journal.start()
        tts.start()
        narration.start()
        opening.start()
        refreshAnnotationColorNames(services.notebook)
    }

    private fun refreshAnnotationColorNames(notebook: NotebookRepository) {
        if (!notebook.supported) return
        scope.launch {
            val result = notebook.annotationColorNames()
            if (result is ApiResult.Success) {
                core.update { it.copy(annotationColorNames = result.value) }
            }
        }
    }

    /** A brightness a finger was still moving is stored, then the reading is closed. */
    fun leave() {
        appearance.keepBrightness()
        host.onLeave()
    }
}

/**
 * The reader of one book: it fetches the book, opens it in the page at the user's position, or at
 * its beginning for a book read again, keeps the position and the reading session in step with
 * the server, and holds what the bars, the sheets and the panels show, the book's marks included. It
 * follows the narration of its book when the player reads it aloud (spec 7).
 * What the user does is in [ReaderActions]; what the screen and its window report is in
 * [ReaderHostEvents].
 */
class ReaderViewModel private constructor(private val reader: Reader) :
    ViewModel(reader.scope),
    ReaderActions,
    ReaderNavigation by reader.navigation,
    ReaderChrome by reader.chrome,
    ReaderPrompts by reader.prompts,
    EndPanelActions by reader.endOfBook,
    SelectionActions by reader.marks.selection,
    HighlightPanelActions by reader.marks.panel,
    MarkListActions by reader.marks.bookmarks,
    SearchActions by reader.search,
    ReaderNarrationActions by reader.narration,
    ReaderJournalActions by reader.journal,
    ReaderTtsActions by reader.tts,
    ReaderHostEvents by reader.host {

    @AssistedInject
    constructor(
        @Assisted bookId: String,
        @Assisted fromStart: Boolean,
        @Assisted narrate: Boolean,
        @Assisted fileId: String?,
        services: ReaderServices,
        @ReaderLeaveScope lasting: CoroutineScope,
        capabilities: SourceCapabilities,
    ) : this(
        Reader(
            BookId(bookId),
            fromStart,
            narrate,
            mainScope(),
            services,
            lasting,
            capabilities,
            fileId = fileId?.let(::FileId),
        ),
    )

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey(Factory::class)
    @ContributesIntoMap(ViewModelScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        /**
         * [bookId] is the book's id as text: an assisted factory takes no id of the app's own. With [fromStart]
         * the book is read again: it opens at its beginning, not at its position. With [narrate] its narration
         * starts from the page the book opens at, unless it is loaded already. When [fileId] is set, that specific
         * file is opened instead of the book's default file.
         */
        fun create(
            bookId: String,
            fromStart: Boolean,
            narrate: Boolean,
            fileId: String? = null,
        ): ReaderViewModel
    }

    val state: StateFlow<ReaderUiState> = reader.core.state.asStateFlow()

    /** What the narration's bar and panel ask of the player, through the reader. */
    val narrationControls: PlayerNarrationActions = reader.narration.panelActions

    /** One collector: each event is delivered once, and kept until it is collected. */
    val events: Flow<ReaderEvent> = reader.core.events.receiveAsFlow()

    override fun onLeave() = reader.leave()

    override fun onNoteLabels(labels: PageNoteLabels) {
        if (labels == reader.core.noteLabels) return
        reader.core.noteLabels = labels
        reader.core.pushSettings()
    }

    override fun onMarkLabels(labels: MarkLabels) {
        reader.core.markLabels = labels
    }

    override fun onCleared() = onLeave()
}
