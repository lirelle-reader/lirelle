package app.tfdn.lirelle.wear.sync

import app.tfdn.lirelle.core.watch.WatchBookManifest
import app.tfdn.lirelle.core.watch.WatchProtocolVersion
import app.tfdn.lirelle.core.watch.WatchTransferState
import app.tfdn.lirelle.core.watch.WatchTransferStatus
import app.tfdn.lirelle.core.watch.WatchTransportSession
import app.tfdn.lirelle.core.watch.WatchWireMessage
import app.tfdn.lirelle.wear.download.WatchDownloadEngine
import app.tfdn.lirelle.wear.download.WatchDownloadOutcome
import app.tfdn.lirelle.wear.storage.WatchLibraryStore
import app.tfdn.lirelle.wear.storage.WatchProgressOutbox
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException

/**
 * Watch-side coordinator for phone ↔ watch sync over Bluetooth RFCOMM.
 *
 * Handles incoming transfer requests, reports live download progress and inventory back to the phone,
 * flushes [WatchProgressOutbox] whenever connected, and routes RFCOMM fallback file chunks.
 */
class WatchSyncController(
    private val scope: CoroutineScope,
    private val store: WatchLibraryStore,
    private val outbox: WatchProgressOutbox,
    private val downloadEngine: WatchDownloadEngine,
    private val deviceName: String,
    private val appVersion: String,
    private val freeStorageBytes: () -> Long,
) {
    private val writeLock = Mutex()
    private val transferJobs = ConcurrentHashMap<String, Job>()
    private val pendingChunks = ConcurrentHashMap<ChunkKey, CompletableDeferred<WatchWireMessage.RelayFileChunk?>>()

    private data class ChunkKey(val transferId: String, val fileIndex: Int, val isCover: Boolean, val offsetBytes: Long)

    @Volatile
    private var activeSession: WatchTransportSession? = null

    private val _phoneConnected = MutableStateFlow(false)
    val phoneConnected: StateFlow<Boolean> = _phoneConnected.asStateFlow()

    private val _activeTransfers = MutableStateFlow<List<WatchTransferState>>(emptyList())
    val activeTransfers: StateFlow<List<WatchTransferState>> = _activeTransfers.asStateFlow()

    /** Attaches an open phone session and runs its message loop until closed. */
    suspend fun runSession(session: WatchTransportSession) {
        activeSession = session
        _phoneConnected.value = true
        try {
            send(
                session,
                WatchWireMessage.Hello(
                    protocolVersion = WatchProtocolVersion,
                    deviceName = deviceName,
                    appVersion = appVersion,
                    freeStorageBytes = freeStorageBytes(),
                    usedStorageBytes = store.usedStorageBytes(),
                ),
            )
            sendInventory(session)
            outbox.pendingBatch()?.let { send(session, it) }
            while (true) {
                val message = session.readMessage() ?: break
                handleMessage(session, message)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            // Peer disconnected.
        } finally {
            if (activeSession === session) {
                activeSession = null
                _phoneConnected.value = false
            }
            failPendingChunks()
            session.close()
        }
    }

    /** Sends any pending outbox updates and sessions if a phone session is currently open. */
    suspend fun flushOutboxIfConnected() {
        val session = activeSession ?: return
        outbox.pendingBatch()?.let { send(session, it) }
    }

    /** Requests a single RFCOMM fallback file chunk from the connected phone. */
    suspend fun fetchRfcommChunk(
        transferId: String,
        fileIndex: Int,
        isCover: Boolean,
        offsetBytes: Long,
    ): WatchWireMessage.RelayFileChunk? {
        val session = activeSession ?: return null
        val key = ChunkKey(transferId, fileIndex, isCover, offsetBytes)
        val deferred = CompletableDeferred<WatchWireMessage.RelayFileChunk?>()
        pendingChunks[key] = deferred
        return try {
            send(
                session,
                WatchWireMessage.RelayFileRequest(
                    transferId = transferId,
                    fileIndex = fileIndex,
                    isCover = isCover,
                    offsetBytes = offsetBytes,
                ),
            )
            deferred.await()
        } finally {
            pendingChunks.remove(key, deferred)
        }
    }

    /** Cancels an active transfer initiated by either watch UI or phone. */
    fun cancelTransfer(transferId: String) {
        transferJobs.remove(transferId)?.cancel()
        val removed = _activeTransfers.value.firstOrNull { it.transferId == transferId }
        _activeTransfers.update { list -> list.filterNot { it.transferId == transferId } }
        if (removed != null) {
            scope.launch {
                activeSession?.let { session ->
                    send(
                        session,
                        WatchWireMessage.TransferProgress(
                            transferId = transferId,
                            bookId = removed.bookId,
                            bytesReceived = removed.bytesReceived,
                            totalBytes = removed.totalBytes,
                            status = WatchTransferStatus.Cancelled,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun handleMessage(session: WatchTransportSession, message: WatchWireMessage) {
        when (message) {
            is WatchWireMessage.SendBookRequest -> startDownload(message.transferId, message.manifest)
            is WatchWireMessage.CancelTransfer -> cancelTransfer(message.transferId)
            is WatchWireMessage.RemoveBook -> {
                store.deleteBook(message.profileId, message.bookId)
                sendInventory(session)
            }
            WatchWireMessage.RequestInventory -> sendInventory(session)
            is WatchWireMessage.ProgressAck -> outbox.acknowledge(message.operationIds, message.sessionIds)
            is WatchWireMessage.RelayFileChunk -> {
                val key = ChunkKey(message.transferId, message.fileIndex, message.isCover, message.offsetBytes)
                pendingChunks.remove(key)?.complete(message)
            }
            is WatchWireMessage.Ping -> send(session, WatchWireMessage.Pong(message.timestampMs))
            is WatchWireMessage.Hello,
            is WatchWireMessage.Pong,
            is WatchWireMessage.InventoryReport,
            is WatchWireMessage.TransferProgress,
            is WatchWireMessage.ProgressBatch,
            is WatchWireMessage.RelayFileRequest,
            -> Unit
        }
    }

    private fun startDownload(transferId: String, manifest: WatchBookManifest) {
        transferJobs.remove(transferId)?.cancel()
        val totalBytes = manifest.tracks.sumOf { it.sizeBytes }
        val initial = WatchTransferState(
            transferId = transferId,
            profileId = manifest.profileId,
            bookId = manifest.bookId,
            title = manifest.title,
            bytesReceived = 0L,
            totalBytes = totalBytes,
            status = WatchTransferStatus.Downloading,
        )
        _activeTransfers.update { list -> list.filterNot { it.transferId == transferId } + initial }
        val job = scope.launch {
            var lastReported = -1L
            val outcome = downloadEngine.download(transferId, manifest) { received, total ->
                val state = initial.copy(bytesReceived = received, totalBytes = total)
                _activeTransfers.update { list -> list.map { if (it.transferId == transferId) state else it } }
                val shouldNotify = received >= total || received - lastReported >= ProgressNotifyStepBytes
                if (shouldNotify) {
                    lastReported = received
                    activeSession?.let { session ->
                        send(
                            session,
                            WatchWireMessage.TransferProgress(
                                transferId = transferId,
                                bookId = manifest.bookId,
                                bytesReceived = received,
                                totalBytes = total,
                                status = WatchTransferStatus.Downloading,
                            ),
                        )
                    }
                }
            }
            finishDownload(transferId, manifest, totalBytes, outcome)
        }
        transferJobs[transferId] = job
    }

    private suspend fun finishDownload(
        transferId: String,
        manifest: WatchBookManifest,
        totalBytes: Long,
        outcome: WatchDownloadOutcome,
    ) {
        transferJobs.remove(transferId)
        _activeTransfers.update { list -> list.filterNot { it.transferId == transferId } }
        val session = activeSession ?: return
        val status = when (outcome) {
            is WatchDownloadOutcome.Completed -> WatchTransferStatus.Completed
            is WatchDownloadOutcome.Failed -> WatchTransferStatus.Failed
            WatchDownloadOutcome.Cancelled -> WatchTransferStatus.Cancelled
        }
        val error = (outcome as? WatchDownloadOutcome.Failed)?.message
        send(
            session,
            WatchWireMessage.TransferProgress(
                transferId = transferId,
                bookId = manifest.bookId,
                bytesReceived = if (status == WatchTransferStatus.Completed) totalBytes else 0L,
                totalBytes = totalBytes,
                status = status,
                error = error,
            ),
        )
        if (status == WatchTransferStatus.Completed) {
            sendInventory(session)
        }
    }

    private suspend fun sendInventory(session: WatchTransportSession) {
        send(
            session,
            WatchWireMessage.InventoryReport(
                books = store.books.value,
                activeTransfers = _activeTransfers.value,
                freeStorageBytes = freeStorageBytes(),
                usedStorageBytes = store.usedStorageBytes(),
            ),
        )
    }

    private suspend fun send(session: WatchTransportSession, message: WatchWireMessage) {
        try {
            writeLock.withLock { session.writeMessage(message) }
        } catch (_: IOException) {
            // Session reader loop will handle disconnect cleanup.
        }
    }

    private fun failPendingChunks() {
        for ((key, deferred) in pendingChunks.entries.toList()) {
            if (pendingChunks.remove(key, deferred)) {
                deferred.complete(null)
            }
        }
    }

    companion object {
        private const val ProgressNotifyStepBytes = 256L * 1024L
    }
}
