package app.tfdn.lirelle.feature.book.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.watch.WatchAudioKind
import app.tfdn.lirelle.core.watch.WatchBridge
import app.tfdn.lirelle.core.watch.WatchConnectionState
import app.tfdn.lirelle.core.watch.WatchSendResult
import app.tfdn.lirelle.core.watch.WatchStoredBook
import app.tfdn.lirelle.core.watch.WatchTransferState
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Exposes paired smartwatch state and transfer actions to the book detail screen. */
@Inject
@ViewModelKey(WatchBookViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class WatchBookViewModel(
    private val bridge: WatchBridge,
) : ViewModel() {

    val connectionState: StateFlow<WatchConnectionState> = bridge.connectionState
    val booksOnWatch: StateFlow<List<WatchStoredBook>> = bridge.booksOnWatch
    val activeTransfers: StateFlow<Map<BookId, WatchTransferState>> = bridge.activeTransfers

    private val _sendingBooks = MutableStateFlow<Set<BookId>>(emptySet())
    val sendingBooks: StateFlow<Set<BookId>> = _sendingBooks.asStateFlow()

    private val _sendErrors = MutableStateFlow<Map<BookId, WatchSendResult>>(emptyMap())
    val sendErrors: StateFlow<Map<BookId, WatchSendResult>> = _sendErrors.asStateFlow()

    fun send(bookId: BookId, kind: WatchAudioKind) {
        if (bookId in _sendingBooks.value || bookId in activeTransfers.value) return
        _sendingBooks.update { it + bookId }
        _sendErrors.update { it - bookId }
        viewModelScope.launch {
            try {
                when (val result = bridge.sendToWatch(bookId, kind)) {
                    is WatchSendResult.Started,
                    WatchSendResult.AlreadyOnWatch,
                    -> _sendErrors.update { it - bookId }
                    WatchSendResult.WatchUnavailable,
                    WatchSendResult.PermissionRequired,
                    WatchSendResult.NoAudioAvailable,
                    is WatchSendResult.Failed,
                    -> _sendErrors.update { it + (bookId to result) }
                }
            } finally {
                _sendingBooks.update { it - bookId }
            }
        }
    }

    fun cancel(bookId: BookId) {
        _sendErrors.update { it - bookId }
        viewModelScope.launch { bridge.cancelTransfer(bookId) }
    }

    fun remove(bookId: BookId) {
        _sendErrors.update { it - bookId }
        viewModelScope.launch { bridge.removeFromWatch(bookId) }
    }
}
