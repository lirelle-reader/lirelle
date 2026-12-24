package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Live connection state between the phone app and a paired smartwatch. */
sealed interface WatchConnectionState {
    data object NoPairedWatch : WatchConnectionState

    data class Disconnected(val deviceName: String) : WatchConnectionState

    data class Connecting(val deviceName: String) : WatchConnectionState

    data class Connected(
        val deviceName: String,
        val freeStorageBytes: Long,
        val usedStorageBytes: Long,
    ) : WatchConnectionState
}

/** Result of asking [WatchBridge] to send a book to the paired smartwatch. */
sealed interface WatchSendResult {
    data class Started(val transferId: String) : WatchSendResult
    data object AlreadyOnWatch : WatchSendResult
    data object WatchUnavailable : WatchSendResult
    data object NoAudioAvailable : WatchSendResult
    data object PermissionRequired : WatchSendResult
    data class Failed(val reason: String) : WatchSendResult
}

/**
 * Platform-neutral phone-side contract for managing a paired smartwatch companion app.
 *
 * Android implements this with 100 % FOSS Bluetooth Classic RFCOMM + ephemeral local Wi-Fi HTTP relay;
 * iOS will implement it with WatchConnectivity in #304.
 */
interface WatchBridge {
    val connectionState: StateFlow<WatchConnectionState>
    val booksOnWatch: StateFlow<List<WatchStoredBook>>
    val activeTransfers: StateFlow<Map<BookId, WatchTransferState>>

    suspend fun sendToWatch(bookId: BookId, kind: WatchAudioKind): WatchSendResult
    suspend fun cancelTransfer(bookId: BookId)
    suspend fun removeFromWatch(bookId: BookId)
    suspend fun syncNow()
    fun refreshDiscovery() = Unit
}

/** No-op implementation used on platforms where smartwatch support is not yet wired. */
object UnsupportedWatchBridge : WatchBridge {
    override val connectionState: StateFlow<WatchConnectionState> =
        MutableStateFlow(WatchConnectionState.NoPairedWatch)
    override val booksOnWatch: StateFlow<List<WatchStoredBook>> = MutableStateFlow(emptyList())
    override val activeTransfers: StateFlow<Map<BookId, WatchTransferState>> = MutableStateFlow(emptyMap())

    override suspend fun sendToWatch(bookId: BookId, kind: WatchAudioKind): WatchSendResult =
        WatchSendResult.WatchUnavailable

    override suspend fun cancelTransfer(bookId: BookId) = Unit
    override suspend fun removeFromWatch(bookId: BookId) = Unit
    override suspend fun syncNow() = Unit
}
