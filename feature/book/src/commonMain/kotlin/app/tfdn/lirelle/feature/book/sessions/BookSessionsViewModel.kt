package app.tfdn.lirelle.feature.book.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.LibraryRepository
import app.tfdn.lirelle.core.library.model.BookSessionItem
import app.tfdn.lirelle.core.library.model.BookSessionType
import app.tfdn.lirelle.core.library.model.BookSessionsStats
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.profile.AppScope
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SessionsPageSize = 25

/** Media filter chip for per-book sessions. */
enum class SessionMediaFilter { All, Read, Listen }

/** Scope filter when a book has multiple reading attempts (rereads). */
enum class SessionReadScope { Current, All }

/** UI state for the per-book Reading History timeline modal. */
data class BookSessionsUiState(
    val sheetOpen: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    val stats: BookSessionsStats? = null,
    val items: List<BookSessionItem> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val mediaFilter: SessionMediaFilter = SessionMediaFilter.All,
    val readScope: SessionReadScope = SessionReadScope.Current,
) {
    val hasMore: Boolean get() = items.size < total

    val latestAttemptId: Long? get() = items.firstOrNull { it.attemptId != null }?.attemptId

    val hasMultipleReads: Boolean
        get() = items.mapNotNull { it.attemptId }.distinct().size > 1

    val hasMultipleMediaTypes: Boolean
        get() {
            val hasRead = items.any { it.type == BookSessionType.Read }
            val hasListen = items.any { it.type == BookSessionType.Listen || it.type == BookSessionType.Tts }
            return hasRead && hasListen
        }

    val filteredItems: List<BookSessionItem>
        get() {
            val byScope = if (hasMultipleReads && readScope == SessionReadScope.Current) {
                val target = latestAttemptId
                items.filter { it.attemptId == target }
            } else {
                items
            }
            return when (mediaFilter) {
                SessionMediaFilter.All -> byScope
                SessionMediaFilter.Read -> byScope.filter { it.type == BookSessionType.Read }
                SessionMediaFilter.Listen -> byScope.filter {
                    it.type == BookSessionType.Listen || it.type == BookSessionType.Tts
                }
            }
        }
}

@AssistedInject
class BookSessionsViewModel(
    @Assisted private val bookIdValue: String,
    private val repository: LibraryRepository,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey(Factory::class)
    @ContributesIntoMap(ViewModelScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(bookIdValue: String): BookSessionsViewModel
    }

    private val bookId = BookId(bookIdValue)
    private val _state = MutableStateFlow(BookSessionsUiState())
    val state: StateFlow<BookSessionsUiState> = _state.asStateFlow()

    private var generation = 0L

    fun open() {
        _state.update { it.copy(sheetOpen = true) }
        if (_state.value.stats == null && !_state.value.loading) {
            loadFirstPage()
        }
    }

    fun close() {
        _state.update { it.copy(sheetOpen = false) }
    }

    fun retry() {
        loadFirstPage()
    }

    fun refresh() {
        if (_state.value.stats != null) loadFirstPage()
    }

    fun selectMediaFilter(filter: SessionMediaFilter) {
        _state.update { it.copy(mediaFilter = filter) }
    }

    fun selectReadScope(scope: SessionReadScope) {
        _state.update { it.copy(readScope = scope) }
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || !current.hasMore) return
        val nextPage = current.page + 1
        val myGen = generation
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            when (val result = repository.bookSessions(bookId, page = nextPage, pageSize = SessionsPageSize)) {
                is ApiResult.Success -> if (myGen == generation) {
                    val page = result.value
                    _state.update { cur ->
                        val merged = (cur.items + page.items).distinctBy { it.id }
                        cur.copy(
                            loadingMore = false,
                            items = merged,
                            total = page.total,
                            page = page.page,
                            stats = page.stats,
                        )
                    }
                }

                is ApiResult.Failure -> if (myGen == generation) {
                    _state.update { it.copy(loadingMore = false) }
                }
            }
        }
    }

    private fun loadFirstPage() {
        val myGen = ++generation
        _state.update { it.copy(loading = true, loadingMore = false, error = false) }
        viewModelScope.launch {
            when (val result = repository.bookSessions(bookId, page = 1, pageSize = SessionsPageSize)) {
                is ApiResult.Success -> if (myGen == generation) {
                    val page = result.value
                    _state.update { cur ->
                        cur.copy(
                            loading = false,
                            loadingMore = false,
                            error = false,
                            stats = page.stats,
                            items = page.items,
                            total = page.total,
                            page = page.page,
                        )
                    }
                }

                is ApiResult.Failure -> if (myGen == generation) {
                    _state.update { it.copy(loading = false, loadingMore = false, error = true) }
                }
            }
        }
    }
}
