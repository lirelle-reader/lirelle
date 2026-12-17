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
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

@HiltViewModel
@Suppress("TooManyFunctions")
class NotebookViewModel @Inject constructor(
    private val repository: NotebookRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(NotebookUiState(supported = repository.supported))
    val state: StateFlow<NotebookUiState> = _state.asStateFlow()

    private var entriesGeneration = 0L
    private var booksLoaded = false
    private var reviewLoaded = false
    private var onThisDayLoaded = false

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
            _state.update { it.copy(colorNames = colors) }
        }
    }

    fun selectTab(tab: NotebookTab) {
        _state.update { it.copy(activeTab = tab) }
        when (tab) {
            NotebookTab.Entries -> Unit
            NotebookTab.Books -> if (!booksLoaded) loadBooks()
            NotebookTab.Review -> if (!reviewLoaded) loadDailyReview()
            NotebookTab.OnThisDay -> if (!onThisDayLoaded) loadOnThisDay()
        }
    }

    fun updateQuery(query: String) {
        _state.update { it.copy(filter = it.filter.copy(query = query)) }
        reloadEntriesAndOverview()
    }

    fun selectKind(kind: NotebookEntryKind?) {
        val kinds = if (kind == null) emptySet() else setOf(kind)
        _state.update { it.copy(filter = it.filter.copy(kinds = kinds)) }
        reloadEntriesAndOverview()
    }

    fun toggleColor(hex: String) {
        val upper = hex.uppercase()
        _state.update { cur ->
            val next = if (upper in cur.filter.colors) cur.filter.colors - upper else cur.filter.colors + upper
            cur.copy(filter = cur.filter.copy(colors = next))
        }
        reloadEntriesAndOverview()
    }

    fun toggleStarred() {
        _state.update { cur -> cur.copy(filter = cur.filter.copy(starredOnly = !cur.filter.starredOnly)) }
        reloadEntriesAndOverview()
    }

    fun toggleHasNote() {
        _state.update { cur -> cur.copy(filter = cur.filter.copy(hasNoteOnly = !cur.filter.hasNoteOnly)) }
        reloadEntriesAndOverview()
    }

    fun selectSort(sort: NotebookSort) {
        if (_state.value.filter.sort == sort) return
        _state.update { cur -> cur.copy(filter = cur.filter.copy(sort = sort)) }
        reloadEntriesAndOverview()
    }

    fun filterByBook(book: NotebookBookLabel) {
        _state.update { cur ->
            cur.copy(
                activeTab = NotebookTab.Entries,
                activeBookTitle = book.title,
                filter = cur.filter.copy(bookId = book.id),
            )
        }
        reloadEntriesAndOverview()
    }

    fun clearBookFilter() {
        _state.update { cur ->
            cur.copy(activeBookTitle = null, filter = cur.filter.copy(bookId = null))
        }
        reloadEntriesAndOverview()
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
        reviewLoaded = true
        _state.update { it.copy(reviewLoading = true, reviewError = false, reviewShuffled = false) }
        viewModelScope.launch {
            when (val res = repository.dailyReview(LocalDate.now().toString())) {
                is ApiResult.Success -> _state.update {
                    it.copy(reviewDeck = res.value, reviewIndex = 0, reviewLoading = false, reviewError = false)
                }
                is ApiResult.Failure -> _state.update { it.copy(reviewLoading = false, reviewError = true) }
            }
        }
    }

    fun shuffleReview() {
        reviewLoaded = true
        _state.update { it.copy(reviewLoading = true, reviewError = false, reviewShuffled = true) }
        viewModelScope.launch {
            val seed = Random.nextInt(1, Int.MAX_VALUE)
            when (val res = repository.shuffleReview(seed, _state.value.filter)) {
                is ApiResult.Success -> _state.update {
                    it.copy(reviewDeck = res.value, reviewIndex = 0, reviewLoading = false, reviewError = false)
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
        onThisDayLoaded = true
        _state.update { it.copy(onThisDayLoading = true, onThisDayError = false) }
        viewModelScope.launch {
            val today = LocalDate.now().toString()
            val tz = ZoneId.systemDefault().id
            when (val res = repository.onThisDay(today, tz)) {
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
            when (repository.saveAnnotationColorNames(draft)) {
                is ApiResult.Success -> {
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
                is ApiResult.Failure -> _state.update {
                    it.copy(colorEditorSaving = false, colorEditorError = true)
                }
            }
        }
    }

    fun reloadEntriesAndOverview() {
        val gen = ++entriesGeneration
        val filter = _state.value.filter
        _state.update { it.copy(entriesLoading = true, entriesError = false) }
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
                            entriesLoading = false,
                            entriesError = !unsupported,
                        )
                    }
                }
            }
        }
    }
}
