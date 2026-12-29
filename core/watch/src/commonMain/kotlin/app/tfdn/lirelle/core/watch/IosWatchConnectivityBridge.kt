package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId
import kotlin.concurrent.Volatile
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Snapshot of the paired Apple Watch session reported by Swift's `WCSessionDelegate` adapter.
 */
data class WatchConnectivitySessionState(
    val isSupported: Boolean = false,
    val isPaired: Boolean = false,
    val isWatchAppInstalled: Boolean = false,
    val isReachable: Boolean = false,
)

/**
 * File metadata handed to `WCSession.transferFile(_:metadata:)` for one audio track or cover image.
 */
data class WatchConnectivityFileSpec(
    val localPath: String,
    val transferId: String,
    val fileIndex: Int,
    val isCover: Boolean,
    val filename: String,
)

/**
 * Kotlin → Swift command bridge implemented by `IosWatchConnectivityAdapter` in `iosApp/Lirelle/`.
 */
interface IosWatchConnectivityHost {
    fun activate()
    fun refreshState()
    fun sendWireMessage(json: String, highPriority: Boolean)
    fun transferFile(spec: WatchConnectivityFileSpec)
    fun cancelFileTransfers(transferId: String)
}

/**
 * Swift → Kotlin callback interface called by `IosWatchConnectivityAdapter` whenever `WCSession` updates.
 */
interface IosWatchConnectivityReceiver {
    fun onSessionStateChanged(
        isSupported: Boolean,
        isPaired: Boolean,
        isWatchAppInstalled: Boolean,
        isReachable: Boolean,
    )

    fun onWireMessageReceived(json: String)
    fun onFileTransferProgress(transferId: String, bytesSent: Long, totalBytes: Long)
    fun onFileTransferFailed(transferId: String, error: String)
}

/**
 * Stages [WatchRelayBundle] assets to local file paths suitable for `WCSession.transferFile`, and cleans
 * up temporary staging directories once transfers finish or cancel.
 */
interface WatchConnectivityFileStager {
    suspend fun stage(
        transferId: String,
        manifest: WatchBookManifest,
        bundle: WatchRelayBundle,
    ): List<WatchConnectivityFileSpec>

    fun cleanup(transferId: String)
    fun shutdown()
}

/**
 * Process-wide registry connecting Swift's `IosWatchConnectivityAdapter` singleton to whichever profile's
 * [IosWatchBridge] is currently open.
 */
object IosWatchConnectivityRegistry : IosWatchConnectivityReceiver {
    @Volatile
    private var host: IosWatchConnectivityHost? = null

    @Volatile
    private var receiver: IosWatchConnectivityReceiver? = null

    private const val MaxPendingMessages = 64

    private val lastState = MutableStateFlow(WatchConnectivitySessionState())
    val sessionState: StateFlow<WatchConnectivitySessionState> = lastState.asStateFlow()

    private val pendingMessages = MutableStateFlow<List<String>>(emptyList())

    fun registerHost(newHost: IosWatchConnectivityHost) {
        host = newHost
        newHost.activate()
        newHost.refreshState()
    }

    fun currentHost(): IosWatchConnectivityHost? = host

    fun attachReceiver(newReceiver: IosWatchConnectivityReceiver) {
        receiver = newReceiver
        val current = lastState.value
        newReceiver.onSessionStateChanged(
            isSupported = current.isSupported,
            isPaired = current.isPaired,
            isWatchAppInstalled = current.isWatchAppInstalled,
            isReachable = current.isReachable,
        )
        val queued = pendingMessages.getAndUpdate { emptyList() }
        queued.forEach(newReceiver::onWireMessageReceived)
    }

    fun detachReceiver(target: IosWatchConnectivityReceiver) {
        if (receiver === target) {
            receiver = null
        }
    }

    override fun onSessionStateChanged(
        isSupported: Boolean,
        isPaired: Boolean,
        isWatchAppInstalled: Boolean,
        isReachable: Boolean,
    ) {
        lastState.value = WatchConnectivitySessionState(
            isSupported = isSupported,
            isPaired = isPaired,
            isWatchAppInstalled = isWatchAppInstalled,
            isReachable = isReachable,
        )
        receiver?.onSessionStateChanged(isSupported, isPaired, isWatchAppInstalled, isReachable)
    }

    override fun onWireMessageReceived(json: String) {
        val current = receiver
        if (current != null) {
            current.onWireMessageReceived(json)
        } else {
            pendingMessages.update { (it + json).takeLast(MaxPendingMessages) }
        }
    }

    override fun onFileTransferProgress(transferId: String, bytesSent: Long, totalBytes: Long) {
        receiver?.onFileTransferProgress(transferId, bytesSent, totalBytes)
    }

    override fun onFileTransferFailed(transferId: String, error: String) {
        receiver?.onFileTransferFailed(transferId, error)
    }
}

/**
 * WatchConnectivity-backed [WatchBridge] used on iOS for #304.
 *
 * Kept in `commonMain` (pure Kotlin + coroutines + okio) so every state transition, message handler,
 * and staging lifecycle path is unit-tested on Linux as well as compiled for iOS.
 */
@OptIn(ExperimentalUuidApi::class)
@Suppress("TooManyFunctions") // Implements WatchBridge + IosWatchConnectivityReceiver lifecycle hooks.
class IosWatchBridge(
    private val scope: CoroutineScope,
    private val hostProvider: () -> IosWatchConnectivityHost?,
    private val stager: WatchConnectivityFileStager,
    private val preparer: WatchBookPreparer,
    private val playbackSink: WatchPlaybackSink,
    private val activeProfileId: () -> String?,
    private val defaultDeviceName: String = "Apple Watch",
) : WatchBridge, IosWatchConnectivityReceiver {

    private val sendMutex = Mutex()
    private val connectionStateFlow = MutableStateFlow<WatchConnectionState>(WatchConnectionState.NoPairedWatch)
    private val booksOnWatchFlow = MutableStateFlow<List<WatchStoredBook>>(emptyList())
    private val activeTransfersFlow = MutableStateFlow<Map<BookId, WatchTransferState>>(emptyMap())
    private val pendingRelays = mutableMapOf<String, WatchRelayBundle>()
    private val pendingSends = mutableSetOf<String>()
    private val terminalTransferIds = ArrayDeque<String>()

    @Volatile
    private var sessionState = WatchConnectivitySessionState()

    @Volatile
    private var lastWatchName: String = defaultDeviceName

    @Volatile
    private var lastFreeBytes: Long = 0L

    @Volatile
    private var lastUsedBytes: Long = 0L

    override val connectionState: StateFlow<WatchConnectionState> = connectionStateFlow.asStateFlow()
    override val booksOnWatch: StateFlow<List<WatchStoredBook>> = booksOnWatchFlow.asStateFlow()
    override val activeTransfers: StateFlow<Map<BookId, WatchTransferState>> = activeTransfersFlow.asStateFlow()

    override fun onSessionStateChanged(
        isSupported: Boolean,
        isPaired: Boolean,
        isWatchAppInstalled: Boolean,
        isReachable: Boolean,
    ) {
        sessionState = WatchConnectivitySessionState(
            isSupported = isSupported,
            isPaired = isPaired,
            isWatchAppInstalled = isWatchAppInstalled,
            isReachable = isReachable,
        )
        when {
            !isSupported || !isPaired || !isWatchAppInstalled -> {
                connectionStateFlow.value = WatchConnectionState.NoPairedWatch
            }
            isReachable -> {
                connectionStateFlow.value = WatchConnectionState.Connected(
                    deviceName = lastWatchName,
                    freeStorageBytes = lastFreeBytes,
                    usedStorageBytes = lastUsedBytes,
                )
                scope.launch { requestInventory() }
            }
            else -> {
                connectionStateFlow.value = WatchConnectionState.Disconnected(lastWatchName)
            }
        }
    }

    override fun onWireMessageReceived(json: String) {
        val message = runCatching {
            WatchProtocolJson.decodeFromString(WatchWireMessage.serializer(), json)
        }.getOrNull() ?: return
        scope.launch { handleMessage(message) }
    }

    override fun onFileTransferProgress(transferId: String, bytesSent: Long, totalBytes: Long) {
        activeTransfersFlow.update { current ->
            val match = current.entries.firstOrNull { it.value.transferId == transferId } ?: return@update current
            val existing = match.value
            if (existing.status == WatchTransferStatus.Downloading && existing.bytesReceived >= bytesSent) {
                return@update current
            }
            current + (
                match.key to existing.copy(
                    bytesReceived = bytesSent,
                    totalBytes = totalBytes.coerceAtLeast(existing.totalBytes),
                    status = WatchTransferStatus.Downloading,
                )
            )
        }
    }

    override fun onFileTransferFailed(transferId: String, error: String) {
        stager.cleanup(transferId)
        pendingRelays.remove(transferId)
        pendingSends.remove(transferId)
        recordTerminalTransfer(transferId)
        activeTransfersFlow.update { current ->
            val match = current.entries.firstOrNull { it.value.transferId == transferId } ?: return@update current
            current - match.key
        }
    }

    override fun refreshDiscovery() {
        hostProvider()?.refreshState()
    }

    override suspend fun sendToWatch(bookId: BookId, kind: WatchAudioKind): WatchSendResult = sendMutex.withLock {
        val host = hostProvider() ?: return@withLock WatchSendResult.WatchUnavailable
        if (!sessionState.isSupported || !sessionState.isPaired || !sessionState.isWatchAppInstalled) {
            return@withLock WatchSendResult.WatchUnavailable
        }
        if (booksOnWatchFlow.value.any { it.bookId == bookId.value }) {
            return@withLock WatchSendResult.AlreadyOnWatch
        }
        activeTransfersFlow.value[bookId]?.let { existing ->
            return@withLock WatchSendResult.Started(existing.transferId)
        }
        val transferId = Uuid.random().toString()
        var capturedBundle: WatchRelayBundle? = null
        val prepared = try {
            preparer.prepare(bookId, kind) { bundle ->
                capturedBundle = bundle
                WatchRelayEndpoint(host = null, port = null, sessionToken = transferId)
            }
        } catch (cancellation: CancellationException) {
            stager.cleanup(transferId)
            throw cancellation
        } catch (@Suppress("TooGenericExceptionCaught") error: Exception) {
            stager.cleanup(transferId)
            return@withLock WatchSendResult.Failed(error.message ?: "Prepare failed")
        }
        when (prepared) {
            WatchPreparedBook.NoAudio -> WatchSendResult.NoAudioAvailable
            is WatchPreparedBook.Failed -> WatchSendResult.Failed(prepared.reason)
            is WatchPreparedBook.Ready -> {
                val bundle = prepared.relayBundle ?: capturedBundle
                dispatchPreparedBook(host, transferId, bookId, prepared.manifest, bundle)
            }
        }
    }

    private suspend fun dispatchPreparedBook(
        host: IosWatchConnectivityHost,
        transferId: String,
        bookId: BookId,
        manifest: WatchBookManifest,
        bundle: WatchRelayBundle?,
    ): WatchSendResult {
        val finalManifest = if (bundle != null && manifest.source is WatchDownloadSourceSpec.WatchConnectivityFiles) {
            manifest.copy(
                source = manifest.source.copy(
                    transferId = transferId,
                    trackCount = bundle.tracks.size,
                    hasCover = bundle.cover != null,
                ),
            )
        } else {
            manifest
        }
        val totalBytes = finalManifest.tracks.sumOf { it.sizeBytes }
        pendingSends += transferId
        activeTransfersFlow.update { current ->
            current + (
                bookId to WatchTransferState(
                    transferId = transferId,
                    profileId = finalManifest.profileId,
                    bookId = bookId.value,
                    title = finalManifest.title,
                    bytesReceived = 0L,
                    totalBytes = totalBytes,
                    status = WatchTransferStatus.Queued,
                )
            )
        }
        if (bundle != null && finalManifest.source is WatchDownloadSourceSpec.WatchConnectivityFiles) {
            pendingRelays[transferId] = bundle
            val staged = try {
                stager.stage(transferId, finalManifest, bundle)
            } catch (cancellation: CancellationException) {
                stager.cleanup(transferId)
                pendingRelays.remove(transferId)
                pendingSends.remove(transferId)
                removeTransferIfMatches(bookId, transferId)
                throw cancellation
            } catch (@Suppress("TooGenericExceptionCaught") error: Exception) {
                stager.cleanup(transferId)
                pendingRelays.remove(transferId)
                pendingSends.remove(transferId)
                removeTransferIfMatches(bookId, transferId)
                return WatchSendResult.Failed(error.message ?: "Staging failed")
            }
            if (activeTransfersFlow.value[bookId]?.transferId != transferId) {
                stager.cleanup(transferId)
                pendingRelays.remove(transferId)
                pendingSends.remove(transferId)
                return WatchSendResult.Failed("Transfer cancelled")
            }
            sendWireMessage(host, WatchWireMessage.SendBookRequest(transferId, finalManifest), highPriority = true)
            staged.forEach(host::transferFile)
        } else {
            sendWireMessage(host, WatchWireMessage.SendBookRequest(transferId, finalManifest), highPriority = true)
        }
        return WatchSendResult.Started(transferId)
    }

    override suspend fun cancelTransfer(bookId: BookId) {
        val transfer = activeTransfersFlow.value[bookId] ?: return
        stager.cleanup(transfer.transferId)
        pendingRelays.remove(transfer.transferId)
        pendingSends.remove(transfer.transferId)
        recordTerminalTransfer(transfer.transferId)
        activeTransfersFlow.update { current -> current - bookId }
        hostProvider()?.let { host ->
            host.cancelFileTransfers(transfer.transferId)
            sendWireMessage(
                host,
                WatchWireMessage.CancelTransfer(transferId = transfer.transferId, bookId = bookId.value),
                highPriority = true,
            )
        }
    }

    override suspend fun removeFromWatch(bookId: BookId) {
        val profileId = activeProfileId() ?: return
        booksOnWatchFlow.update { list -> list.filterNot { it.bookId == bookId.value && it.profileId == profileId } }
        hostProvider()?.let { host ->
            sendWireMessage(
                host,
                WatchWireMessage.RemoveBook(profileId = profileId, bookId = bookId.value),
                highPriority = true,
            )
        }
    }

    override suspend fun syncNow() {
        refreshDiscovery()
        requestInventory()
    }

    fun close() {
        pendingRelays.keys.toList().forEach(stager::cleanup)
        pendingRelays.clear()
        pendingSends.clear()
        terminalTransferIds.clear()
        stager.shutdown()
    }

    private suspend fun requestInventory() {
        val host = hostProvider() ?: return
        if (!sessionState.isSupported || !sessionState.isPaired || !sessionState.isWatchAppInstalled) return
        sendWireMessage(host, WatchWireMessage.RequestInventory, highPriority = true)
    }

    private suspend fun handleMessage(message: WatchWireMessage) {
        when (message) {
            is WatchWireMessage.Hello -> {
                lastWatchName = message.deviceName.ifBlank { defaultDeviceName }
                lastFreeBytes = message.freeStorageBytes
                lastUsedBytes = message.usedStorageBytes
                connectionStateFlow.value = WatchConnectionState.Connected(
                    deviceName = lastWatchName,
                    freeStorageBytes = lastFreeBytes,
                    usedStorageBytes = lastUsedBytes,
                )
                requestInventory()
            }
            is WatchWireMessage.InventoryReport -> handleInventory(message)
            is WatchWireMessage.TransferProgress -> handleTransferProgress(message)
            is WatchWireMessage.ProgressBatch -> handleProgressBatch(message)
            is WatchWireMessage.Ping -> hostProvider()?.let { host ->
                sendWireMessage(host, WatchWireMessage.Pong(message.timestampMs), highPriority = true)
            }
            is WatchWireMessage.Pong,
            is WatchWireMessage.SendBookRequest,
            is WatchWireMessage.CancelTransfer,
            is WatchWireMessage.RemoveBook,
            WatchWireMessage.RequestInventory,
            is WatchWireMessage.ProgressAck,
            is WatchWireMessage.RelayFileRequest,
            is WatchWireMessage.RelayFileChunk,
            -> Unit
        }
    }

    private fun handleInventory(report: WatchWireMessage.InventoryReport) {
        val profileId = activeProfileId()
        booksOnWatchFlow.value = if (profileId != null) {
            report.books.filter { it.profileId == profileId }
        } else {
            emptyList()
        }
        val reportedByBook = report.activeTransfers
            .filter { profileId != null && it.profileId == profileId && it.transferId !in terminalTransferIds }
            .associateBy { BookId(it.bookId) }
        val reportedTransferIds = report.activeTransfers
            .filter { it.transferId !in terminalTransferIds }
            .mapTo(mutableSetOf()) { it.transferId }
        val completedBookIds = booksOnWatchFlow.value.mapTo(mutableSetOf()) { it.bookId }
        pendingSends.removeAll { id ->
            id in reportedTransferIds ||
                activeTransfersFlow.value.values.any { it.transferId == id && it.bookId in completedBookIds }
        }
        activeTransfersFlow.value.values
            .filter { it.status == WatchTransferStatus.Queued && it.transferId !in reportedTransferIds }
            .forEach { stale ->
                // Only clean up stale transfers if the watch already knows nothing about them AND
                // we do not still hold a freshly queued/staged local transfer in flight.
                if (stale.transferId !in pendingRelays && stale.transferId !in pendingSends) {
                    stager.cleanup(stale.transferId)
                }
            }
        val keptPending = activeTransfersFlow.value.filterValues {
            it.transferId in pendingSends || it.transferId in pendingRelays
        }
        activeTransfersFlow.value = keptPending + reportedByBook
        lastFreeBytes = report.freeStorageBytes
        lastUsedBytes = report.usedStorageBytes
        connectionStateFlow.value = WatchConnectionState.Connected(
            deviceName = lastWatchName,
            freeStorageBytes = lastFreeBytes,
            usedStorageBytes = lastUsedBytes,
        )
    }

    private suspend fun handleTransferProgress(progress: WatchWireMessage.TransferProgress) {
        val bookId = BookId(progress.bookId)
        val terminal = progress.status == WatchTransferStatus.Completed ||
            progress.status == WatchTransferStatus.Failed ||
            progress.status == WatchTransferStatus.Cancelled
        if (terminal) {
            stager.cleanup(progress.transferId)
            pendingRelays.remove(progress.transferId)
            pendingSends.remove(progress.transferId)
            recordTerminalTransfer(progress.transferId)
            removeTransferIfMatches(bookId, progress.transferId)
            if (progress.status == WatchTransferStatus.Completed) {
                requestInventory()
            }
        } else {
            if (progress.transferId in terminalTransferIds) return
            val currentEntry = activeTransfersFlow.value[bookId]
            if (currentEntry == null) {
                requestInventory()
                return
            }
            pendingSends.remove(progress.transferId)
            activeTransfersFlow.update { current ->
                val existing = current[bookId] ?: return@update current
                if (existing.transferId != progress.transferId) {
                    return@update current
                }
                current + (
                    bookId to WatchTransferState(
                        transferId = progress.transferId,
                        profileId = existing.profileId,
                        bookId = progress.bookId,
                        title = existing.title,
                        bytesReceived = progress.bytesReceived,
                        totalBytes = progress.totalBytes,
                        status = progress.status,
                        error = progress.error,
                    )
                )
            }
        }
    }

    private suspend fun handleProgressBatch(batch: WatchWireMessage.ProgressBatch) {
        val profileId = activeProfileId() ?: return
        val matchingUpdates = batch.updates.filter { it.profileId == profileId }
        val matchingSessions = batch.sessions.filter { it.profileId == profileId }
        if (matchingUpdates.isEmpty() && matchingSessions.isEmpty()) return
        val ack = playbackSink.ingest(matchingUpdates, matchingSessions)
        if (ack.acceptedOperationIds.isNotEmpty() || ack.acceptedSessionIds.isNotEmpty()) {
            hostProvider()?.let { host ->
                sendWireMessage(
                    host,
                    WatchWireMessage.ProgressAck(
                        operationIds = ack.acceptedOperationIds,
                        sessionIds = ack.acceptedSessionIds,
                    ),
                    highPriority = false,
                )
            }
        }
    }

    private fun removeTransferIfMatches(bookId: BookId, transferId: String) {
        activeTransfersFlow.update { current ->
            if (current[bookId]?.transferId == transferId) current - bookId else current
        }
    }

    private fun recordTerminalTransfer(transferId: String) {
        if (transferId in terminalTransferIds) return
        terminalTransferIds.addLast(transferId)
        while (terminalTransferIds.size > MaxTerminalTransferIds) {
            terminalTransferIds.removeFirst()
        }
    }

    private companion object {
        const val MaxTerminalTransferIds = 64
    }

    private fun sendWireMessage(
        host: IosWatchConnectivityHost,
        message: WatchWireMessage,
        highPriority: Boolean,
    ) {
        val json = WatchProtocolJson.encodeToString(WatchWireMessage.serializer(), message)
        host.sendWireMessage(json, highPriority)
    }
}
