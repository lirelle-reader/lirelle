package app.tfdn.lirelle.feature.book.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.watch.WatchAudioKind
import app.tfdn.lirelle.core.watch.WatchBridge
import app.tfdn.lirelle.core.watch.WatchConnectionState
import app.tfdn.lirelle.core.watch.WatchStoredBook
import app.tfdn.lirelle.core.watch.WatchTransferState
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.StateFlow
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

    fun send(bookId: BookId, kind: WatchAudioKind) {
        viewModelScope.launch { bridge.sendToWatch(bookId, kind) }
    }

    fun cancel(bookId: BookId) {
        viewModelScope.launch { bridge.cancelTransfer(bookId) }
    }

    fun remove(bookId: BookId) {
        viewModelScope.launch { bridge.removeFromWatch(bookId) }
    }
}
