package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import okio.IOException

/**
 * Handles incoming [WatchWireMessage] frames for [DefaultWatchBridge], keeping the bridge class focused
 * on connection lifecycle and public commands.
 */
@OptIn(ExperimentalEncodingApi::class)
internal class WatchBridgeMessageHandler(
    private val relay: WatchRelayHost,
    private val playbackSink: WatchPlaybackSink,
    private val activeProfileId: () -> String?,
    private val connectionState: MutableStateFlow<WatchConnectionState>,
    private val booksOnWatch: MutableStateFlow<List<WatchStoredBook>>,
    private val activeTransfers: MutableStateFlow<Map<BookId, WatchTransferState>>,
    private val send: suspend (WatchTransportSession, WatchWireMessage) -> Unit,
) {
    fun recordQueuedTransfer(transferId: String, bookId: BookId, manifest: WatchBookManifest) {
        val totalBytes = manifest.tracks.sumOf { it.sizeBytes }
        activeTransfers.update { current ->
            current + (
                bookId to WatchTransferState(
                    transferId = transferId,
                    profileId = manifest.profileId,
                    bookId = bookId.value,
                    title = manifest.title,
                    bytesReceived = 0L,
                    totalBytes = totalBytes,
                    status = WatchTransferStatus.Queued,
                )
            )
        }
    }

    fun removeTransferIfMatches(bookId: BookId, transferId: String) {
        activeTransfers.update { current ->
            if (current[bookId]?.transferId == transferId) current - bookId else current
        }
    }

    suspend fun handle(session: WatchTransportSession, message: WatchWireMessage) {
        when (message) {
            is WatchWireMessage.Hello -> {
                connectionState.value = WatchConnectionState.Connected(
                    deviceName = message.deviceName.ifBlank { session.deviceName },
                    freeStorageBytes = message.freeStorageBytes,
                    usedStorageBytes = message.usedStorageBytes,
                )
            }
            is WatchWireMessage.InventoryReport -> handleInventory(session, message)
            is WatchWireMessage.TransferProgress -> handleTransferProgress(session, message)
            is WatchWireMessage.ProgressBatch -> handleProgressBatch(session, message)
            is WatchWireMessage.RelayFileRequest -> handleRelayFileRequest(session, message)
            is WatchWireMessage.Ping -> send(session, WatchWireMessage.Pong(message.timestampMs))
            is WatchWireMessage.Pong,
            is WatchWireMessage.SendBookRequest,
            is WatchWireMessage.CancelTransfer,
            is WatchWireMessage.RemoveBook,
            WatchWireMessage.RequestInventory,
            is WatchWireMessage.ProgressAck,
            is WatchWireMessage.RelayFileChunk,
            -> Unit
        }
    }

    private fun handleInventory(session: WatchTransportSession, report: WatchWireMessage.InventoryReport) {
        val profileId = activeProfileId()
        booksOnWatch.value = if (profileId != null) {
            report.books.filter { it.profileId == profileId }
        } else {
            emptyList()
        }
        val reportedByBook = report.activeTransfers
            .filter { profileId != null && it.profileId == profileId }
            .associateBy { BookId(it.bookId) }
        val reportedTransferIds = report.activeTransfers.mapTo(mutableSetOf()) { it.transferId }
        val staleQueued = activeTransfers.value.values.filter {
            it.status == WatchTransferStatus.Queued && it.transferId !in reportedTransferIds
        }
        staleQueued.forEach { relay.unregister(it.transferId) }
        activeTransfers.value = reportedByBook
        val currentName = (connectionState.value as? WatchConnectionState.Connected)?.deviceName
            ?: session.deviceName
        connectionState.value = WatchConnectionState.Connected(
            deviceName = currentName,
            freeStorageBytes = report.freeStorageBytes,
            usedStorageBytes = report.usedStorageBytes,
        )
    }

    private suspend fun handleTransferProgress(
        session: WatchTransportSession,
        progress: WatchWireMessage.TransferProgress,
    ) {
        val bookId = BookId(progress.bookId)
        val terminal = progress.status == WatchTransferStatus.Completed ||
            progress.status == WatchTransferStatus.Failed ||
            progress.status == WatchTransferStatus.Cancelled
        if (terminal) {
            relay.unregister(progress.transferId)
            activeTransfers.update { current ->
                if (current[bookId]?.transferId == progress.transferId) current - bookId else current
            }
            if (progress.status == WatchTransferStatus.Completed) {
                send(session, WatchWireMessage.RequestInventory)
            }
        } else {
            activeTransfers.update { current ->
                val existing = current[bookId]
                if (existing != null && existing.transferId != progress.transferId) {
                    return@update current
                }
                current + (
                    bookId to WatchTransferState(
                        transferId = progress.transferId,
                        profileId = existing?.profileId ?: activeProfileId().orEmpty(),
                        bookId = progress.bookId,
                        title = existing?.title.orEmpty(),
                        bytesReceived = progress.bytesReceived,
                        totalBytes = progress.totalBytes,
                        status = progress.status,
                        error = progress.error,
                    )
                )
            }
        }
    }

    private suspend fun handleProgressBatch(
        session: WatchTransportSession,
        batch: WatchWireMessage.ProgressBatch,
    ) {
        val profileId = activeProfileId() ?: return
        val matchingUpdates = batch.updates.filter { it.profileId == profileId }
        val matchingSessions = batch.sessions.filter { it.profileId == profileId }
        if (matchingUpdates.isEmpty() && matchingSessions.isEmpty()) return
        val ack = playbackSink.ingest(matchingUpdates, matchingSessions)
        if (ack.acceptedOperationIds.isNotEmpty() || ack.acceptedSessionIds.isNotEmpty()) {
            send(
                session,
                WatchWireMessage.ProgressAck(
                    operationIds = ack.acceptedOperationIds,
                    sessionIds = ack.acceptedSessionIds,
                ),
            )
        }
    }

    private suspend fun handleRelayFileRequest(
        session: WatchTransportSession,
        request: WatchWireMessage.RelayFileRequest,
    ) {
        val chunk = try {
            relay.readChunk(
                transferId = request.transferId,
                fileIndex = request.fileIndex,
                isCover = request.isCover,
                offsetBytes = request.offsetBytes,
            )
        } catch (_: IOException) {
            // Contain local/remote asset read errors to the requesting transfer instead of dropping the session.
            null
        } ?: return
        send(
            session,
            WatchWireMessage.RelayFileChunk(
                transferId = request.transferId,
                fileIndex = request.fileIndex,
                isCover = request.isCover,
                offsetBytes = request.offsetBytes,
                dataBase64 = Base64.encode(chunk.bytes),
                eof = chunk.eof,
            ),
        )
    }
}
