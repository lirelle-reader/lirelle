package app.tfdn.lirelle.feature.settings.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.session.profile.ViewModelScope
import app.tfdn.lirelle.core.watch.WatchBridge
import app.tfdn.lirelle.core.watch.WatchConnectionState
import app.tfdn.lirelle.core.watch.WatchStoredBook
import app.tfdn.lirelle.core.watch.WatchTransferState
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** State and actions for the Smartwatch settings page. */
@Inject
@ViewModelKey(WatchSettingsViewModel::class)
@ContributesIntoMap(ViewModelScope::class)
class WatchSettingsViewModel(
    private val bridge: WatchBridge,
) : ViewModel() {

    val connectionState: StateFlow<WatchConnectionState> = bridge.connectionState
    val booksOnWatch: StateFlow<List<WatchStoredBook>> = bridge.booksOnWatch
    val activeTransfers: StateFlow<Map<BookId, WatchTransferState>> = bridge.activeTransfers

    fun refreshDiscovery() {
        bridge.refreshDiscovery()
    }

    fun syncNow() {
        viewModelScope.launch { bridge.syncNow() }
    }

    fun cancelTransfer(bookId: String) {
        viewModelScope.launch { bridge.cancelTransfer(BookId(bookId)) }
    }

    fun removeFromWatch(bookId: String) {
        viewModelScope.launch { bridge.removeFromWatch(BookId(bookId)) }
    }
}
