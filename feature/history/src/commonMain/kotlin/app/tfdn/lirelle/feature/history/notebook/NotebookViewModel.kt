package app.tfdn.lirelle.feature.history.notebook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.NotebookRepository
import app.tfdn.lirelle.core.library.model.NotebookBookLabel
import app.tfdn.lirelle.core.library.model.NotebookBookRow
import app.tfdn.lirelle.core.library.model.NotebookEntry
import app.tfdn.lirelle.core.library.model.NotebookEntryKind
import app.tfdn.lirelle.core.library.model.NotebookFilter
import app.tfdn.lirelle.core.library.model.NotebookOnThisDay
import app.tfdn.lirelle.core.library.model.NotebookOverview
import app.tfdn.lirelle.core.library.model.NotebookReviewDeck
import app.tfdn.lirelle.core.library.model.NotebookSort
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlin.random.Random
import kotlin.time.Clock
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/** Top-level tab of the library-wide Notebook screen. */
enum class NotebookTab {
    Entries,
    Books,
    Review,
    OnThisDay,
}

/** Full UI state for the library-wide Notebook screen and custom color-name editor. */
data class NotebookUiState(
    val supported: Boolean = false,
    val activeTab: NotebookTab = NotebookTab.Entries,
    val filter: NotebookFilter = NotebookFilter(),
    val activeBookTitle: String? = null,
    val overview: NotebookOverview? = null,
    val entries: List<NotebookEntry> = emptyList(),
    val entryBooks: Map<BookId, NotebookBookLabel> = emptyMap(),
    val entriesNextCursor: String? = null,
    val entriesLoading: Boolean = false,
    val entriesLoadingMore: Boolean = false,
    val entriesError: Boolean = false,
    val books: List<NotebookBookRow> = emptyList(),
    val booksNextCursor: String? = null,
    val booksLoading: Boolean = false,
    val booksLoadingMore: Boolean = false,
    val booksError: Boolean = false,
    val reviewDeck: NotebookReviewDeck? = null,
    val reviewIndex: Int = 0,
    val reviewShuffled: Boolean = false,
    val reviewLoading: Boolean = false,
    val reviewError: Boolean = false,
    val onThisDay: NotebookOnThisDay? = null,
    val onThisDayLoading: Boolean = false,
    val onThisDayError: Boolean = false,
    val colorNames: Map<String, String> = emptyMap(),
    val colorEditorOpen: Boolean = false,
    val colorEditorSaving: Boolean = false,
    val colorEditorError: Boolean = false,
)

@Inject
@ViewModelKey(NotebookViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
@Suppress("TooManyFunctions")
class NotebookViewModel(
    private val repository: NotebookRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(NotebookUiState(supported = repository.supported))
    val state: StateFlow<NotebookUiState> = _state.asStateFlow()

    private var entriesGeneration = 0L
    private var booksLoaded = false
    private var reviewLoadedDate: LocalDate? = null
    private var onThisDayLoadedDate: LocalDate? = null
    private var colorNamesSaved = false

    init {
        if (repository.supported) {
            loadInitial()
        }
    }

    fun loadInitial() {
        if (!repository.supported) return
        viewModelScope.launch {
            val colorsDeferred = async { repository.annotationColorNames() }
            reloadEntriesAndOverview()
            val colors = (colorsDeferred.await() as? ApiResult.Success)?.value.orEmpty()
            if (!colorNamesSaved) {
                _state.update { it.copy(colorNames = colors) }
            }
        }
    }

    fun selectTab(tab: NotebookTab) {
        _state.update { it.copy(activeTab = tab) }
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        when (tab) {
            NotebookTab.Entries -> Unit
            NotebookTab.Books -> if (!booksLoaded) loadBooks()
            NotebookTab.Review -> if (reviewLoadedDate != today) loadDailyReview()
            NotebookTab.OnThisDay -> if (onThisDayLoadedDate != today) loadOnThisDay()
        }
    }

    fun updateQuery(query: String) {
        _state.update { it.copy(filter = it.filter.copy(query = query)) }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun selectKind(kind: NotebookEntryKind?) {
        val kinds = if (kind == null) emptySet() else setOf(kind)
        _state.update { it.copy(filter = it.filter.copy(kinds = kinds)) }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun toggleColor(hex: String) {
        val upper = hex.uppercase()
        _state.update { cur ->
            val next = if (upper in cur.filter.colors) cur.filter.colors - upper else cur.filter.colors + upper
            cur.copy(filter = cur.filter.copy(colors = next))
        }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun toggleStarred() {
        _state.update { cur -> cur.copy(filter = cur.filter.copy(starredOnly = !cur.filter.starredOnly)) }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun toggleHasNote() {
        _state.update { cur -> cur.copy(filter = cur.filter.copy(hasNoteOnly = !cur.filter.hasNoteOnly)) }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun selectSort(sort: NotebookSort) {
        if (_state.value.filter.sort == sort) return
        _state.update { cur -> cur.copy(filter = cur.filter.copy(sort = sort)) }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun filterByBook(book: NotebookBookLabel) {
        _state.update { cur ->
            cur.copy(
                activeTab = NotebookTab.Entries,
                activeBookTitle = book.title,
                filter = cur.filter.copy(bookId = book.id),
            )
        }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun clearBookFilter() {
        _state.update { cur ->
            cur.copy(activeBookTitle = null, filter = cur.filter.copy(bookId = null))
        }
        reloadEntriesAndOverview(clearExisting = true)
    }

    fun loadMoreEntries() {
        val cur = _state.value
        val cursor = cur.entriesNextCursor ?: return
        if (cur.entriesLoadingMore || cur.entriesLoading) return
        val gen = entriesGeneration
        _state.update { it.copy(entriesLoadingMore = true) }
        viewModelScope.launch {
            val result = repository.entries(filter = cur.filter, cursor = cursor)
            if (gen != entriesGeneration) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { s ->
                    s.copy(
                        entries = s.entries + result.value.items,
                        entryBooks = s.entryBooks + result.value.books,
                        entriesNextCursor = result.value.nextCursor,
                        entriesLoadingMore = false,
                    )
                }
                is ApiResult.Failure -> _state.update { it.copy(entriesLoadingMore = false) }
            }
        }
    }

    fun loadBooks() {
        booksLoaded = true
        _state.update { it.copy(booksLoading = true, booksError = false) }
        viewModelScope.launch {
            when (val res = repository.books()) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        books = res.value.items,
                        booksNextCursor = res.value.nextCursor,
                        booksLoading = false,
                        booksError = false,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(booksLoading = false, booksError = true)
                }
            }
        }
    }

    fun loadMoreBooks() {
        val cur = _state.value
        val cursor = cur.booksNextCursor ?: return
        if (cur.booksLoadingMore || cur.booksLoading) return
        _state.update { it.copy(booksLoadingMore = true) }
        viewModelScope.launch {
            when (val res = repository.books(cursor = cursor)) {
                is ApiResult.Success -> _state.update { s ->
                    s.copy(
                        books = s.books + res.value.items,
                        booksNextCursor = res.value.nextCursor,
                        booksLoadingMore = false,
                    )
                }
                is ApiResult.Failure -> _state.update { it.copy(booksLoadingMore = false) }
            }
        }
    }

    fun loadDailyReview() {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        reviewLoadedDate = today
        _state.update { it.copy(reviewLoading = true, reviewError = false) }
        viewModelScope.launch {
            when (val res = repository.dailyReview(today.toString())) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        reviewDeck = res.value,
                        reviewIndex = 0,
                        reviewShuffled = false,
                        reviewLoading = false,
                        reviewError = false,
                    )
                }
                is ApiResult.Failure -> _state.update { it.copy(reviewLoading = false, reviewError = true) }
            }
        }
    }

    fun shuffleReview() {
        reviewLoadedDate = Clock.System.todayIn(TimeZone.currentSystemDefault())
        _state.update { it.copy(reviewLoading = true, reviewError = false) }
        viewModelScope.launch {
            val seed = Random.nextInt(1, Int.MAX_VALUE)
            when (val res = repository.shuffleReview(seed, _state.value.filter)) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        reviewDeck = res.value,
                        reviewIndex = 0,
                        reviewShuffled = true,
                        reviewLoading = false,
                        reviewError = false,
                    )
                }
                is ApiResult.Failure -> _state.update { it.copy(reviewLoading = false, reviewError = true) }
            }
        }
    }

    fun stepReview(delta: Int) {
        _state.update { cur ->
            val size = cur.reviewDeck?.items?.size ?: 0
            if (size == 0) cur else cur.copy(reviewIndex = (cur.reviewIndex + delta).coerceIn(0, size - 1))
        }
    }

    fun loadOnThisDay() {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        onThisDayLoadedDate = today
        _state.update { it.copy(onThisDayLoading = true, onThisDayError = false) }
        viewModelScope.launch {
            val tz = TimeZone.currentSystemDefault().id
            when (val res = repository.onThisDay(today.toString(), tz)) {
                is ApiResult.Success -> _state.update {
                    it.copy(onThisDay = res.value, onThisDayLoading = false, onThisDayError = false)
                }
                is ApiResult.Failure -> _state.update { it.copy(onThisDayLoading = false, onThisDayError = true) }
            }
        }
    }

    fun openColorEditor() {
        _state.update { it.copy(colorEditorOpen = true, colorEditorError = false) }
    }

    fun closeColorEditor() {
        _state.update { it.copy(colorEditorOpen = false, colorEditorError = false) }
    }

    fun saveColorNames(draft: Map<String, String>) {
        _state.update { it.copy(colorEditorSaving = true, colorEditorError = false) }
        viewModelScope.launch {
            when (val res = repository.saveAnnotationColorNames(draft)) {
                is ApiResult.Success -> {
                    colorNamesSaved = true
                    val normalized = draft.entries
                        .mapNotNull { (k, v) ->
                            val t = v.trim().take(NotebookRepository.MaxColorNameLength)
                            if (t.isEmpty()) null else k.uppercase() to t
                        }
                        .toMap()
                    _state.update {
                        it.copy(
                            colorNames = normalized,
                            colorEditorSaving = false,
                            colorEditorOpen = false,
                            colorEditorError = false,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    val lockedOrMissing = res.error == ApiError.NotFound
                    _state.update {
                        it.copy(
                            colorEditorSaving = false,
                            colorEditorOpen = !lockedOrMissing,
                            colorEditorError = !lockedOrMissing,
                        )
                    }
                }
            }
        }
    }

    fun reloadEntriesAndOverview(clearExisting: Boolean = false) {
        val gen = ++entriesGeneration
        val filter = _state.value.filter
        _state.update { cur ->
            cur.copy(
                entriesLoading = true,
                entriesLoadingMore = false,
                entriesError = false,
                entries = if (clearExisting) emptyList() else cur.entries,
                entriesNextCursor = if (clearExisting) null else cur.entriesNextCursor,
            )
        }
        viewModelScope.launch {
            val overviewDeferred = async { repository.overview(filter) }
            val entriesDeferred = async { repository.entries(filter) }
            val overviewResult = overviewDeferred.await()
            val entriesResult = entriesDeferred.await()
            if (gen != entriesGeneration) return@launch
            when (entriesResult) {
                is ApiResult.Success -> {
                    val overview = (overviewResult as? ApiResult.Success)?.value ?: _state.value.overview
                    _state.update { cur ->
                        cur.copy(
                            supported = true,
                            overview = overview,
                            entries = entriesResult.value.items,
                            entryBooks = entriesResult.value.books,
                            entriesNextCursor = entriesResult.value.nextCursor,
                            entriesLoading = false,
                            entriesError = false,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    val unsupported = entriesResult.error == ApiError.NotFound
                    _state.update { cur ->
                        cur.copy(
                            supported = !unsupported,
                            entries = emptyList(),
                            entriesNextCursor = null,
                            entriesLoading = false,
                            entriesError = !unsupported,
                        )
                    }
                }
            }
        }
    }
}
