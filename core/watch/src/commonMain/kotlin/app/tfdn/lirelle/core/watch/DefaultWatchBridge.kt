package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.IOException

/**
 * Platform-neutral phone-side [WatchBridge] orchestrator.
 *
 * Drives the framed wire session ([WatchTransport]), registers/cleans up ephemeral relay transfers
 * ([WatchRelayHost]), serves RFCOMM fallback chunks, and routes incoming watch playback progress into
 * [WatchPlaybackSink].
 */
@OptIn(ExperimentalUuidApi::class)
class DefaultWatchBridge(
    private val scope: CoroutineScope,
    private val transport: WatchTransport,
    private val relay: WatchRelayHost,
    private val preparer: WatchBookPreparer,
    playbackSink: WatchPlaybackSink,
    private val activeProfileId: () -> String?,
    private val phoneName: String = "Android",
    private val appVersion: String = "1.0.0",
) : WatchBridge {

    private val sessionLock = Mutex()
    private val writeLock = Mutex()

    private var activeSession: WatchTransportSession? = null
    private var readerJob: Job? = null
    private var selectedDevice: WatchPeerDevice? = null

    private val _connectionState = MutableStateFlow<WatchConnectionState>(WatchConnectionState.NoPairedWatch)
    override val connectionState: StateFlow<WatchConnectionState> = _connectionState.asStateFlow()

    private val _booksOnWatch = MutableStateFlow<List<WatchStoredBook>>(emptyList())
    override val booksOnWatch: StateFlow<List<WatchStoredBook>> = _booksOnWatch.asStateFlow()

    private val _activeTransfers = MutableStateFlow<Map<BookId, WatchTransferState>>(emptyMap())
    override val activeTransfers: StateFlow<Map<BookId, WatchTransferState>> = _activeTransfers.asStateFlow()

    private val messageHandler = WatchBridgeMessageHandler(
        relay = relay,
        playbackSink = playbackSink,
        activeProfileId = activeProfileId,
        connectionState = _connectionState,
        booksOnWatch = _booksOnWatch,
        activeTransfers = _activeTransfers,
        send = { session, msg ->
            try {
                writeLock.withLock { session.writeMessage(msg) }
            } catch (_: IOException) {
                sessionLock.withLock { disconnectLocked(session) }
            }
        },
    )

    /** Refreshes the paired watch list without opening a socket. */
    override fun refreshDiscovery() {
        val previousAddress = selectedDevice?.address
        if (!transport.hasPermission()) {
            selectedDevice = null
            _booksOnWatch.value = emptyList()
            _activeTransfers.value = emptyMap()
            _connectionState.value = WatchConnectionState.NoPairedWatch
            return
        }
        val watches = transport.bondedWatches()
        val chosen = selectedDevice?.takeIf { sel -> watches.any { it.address == sel.address } }
            ?: watches.firstOrNull { it.isWatchClass }
            ?: watches.firstOrNull()
        selectedDevice = chosen
        if (chosen?.address != previousAddress) {
            _booksOnWatch.value = emptyList()
            _activeTransfers.value = emptyMap()
        }
        if (activeSession == null) {
            _connectionState.value = if (chosen == null) {
                WatchConnectionState.NoPairedWatch
            } else {
                WatchConnectionState.Disconnected(chosen.name)
            }
        }
    }

    /** Attaches an already-opened incoming session (e.g. watch-initiated RFCOMM sync). */
    suspend fun attachIncomingSession(session: WatchTransportSession) {
        sessionLock.withLock { installSessionLocked(session) }
        try {
            writeLock.withLock {
                session.writeMessage(
                    WatchWireMessage.Hello(
                        protocolVersion = WatchProtocolVersion,
                        deviceName = phoneName,
                        appVersion = appVersion,
                        freeStorageBytes = 0L,
                    ),
                )
                session.writeMessage(WatchWireMessage.RequestInventory)
            }
        } catch (_: IOException) {
            sessionLock.withLock { disconnectLocked(session) }
        }
    }

    override suspend fun sendToWatch(bookId: BookId, kind: WatchAudioKind): WatchSendResult {
        val profileId = activeProfileId()
        val preflightFailure = when {
            !transport.hasPermission() -> WatchSendResult.PermissionRequired
            profileId == null -> WatchSendResult.Failed("No active profile")
            _booksOnWatch.value.any { it.profileId == profileId && it.bookId == bookId.value } ->
                WatchSendResult.AlreadyOnWatch
            else -> null
        }
        if (preflightFailure != null) return preflightFailure
        val session = ensureConnected() ?: return WatchSendResult.WatchUnavailable
        val transferId = Uuid.random().toString()
        val prepared = try {
            preparer.prepare(bookId, kind) { bundle -> relay.register(transferId, bundle) }
        } catch (cancellation: CancellationException) {
            relay.unregister(transferId)
            throw cancellation
        }
        return when (prepared) {
            WatchPreparedBook.NoAudio -> {
                relay.unregister(transferId)
                WatchSendResult.NoAudioAvailable
            }
            is WatchPreparedBook.Failed -> {
                relay.unregister(transferId)
                WatchSendResult.Failed(prepared.reason)
            }
            is WatchPreparedBook.Ready -> {
                messageHandler.recordQueuedTransfer(transferId, bookId, prepared.manifest)
                try {
                    withContext(NonCancellable) {
                        writeLock.withLock {
                            session.writeMessage(WatchWireMessage.SendBookRequest(transferId, prepared.manifest))
                        }
                    }
                    WatchSendResult.Started(transferId)
                } catch (error: IOException) {
                    relay.unregister(transferId)
                    messageHandler.removeTransferIfMatches(bookId, transferId)
                    sessionLock.withLock { disconnectLocked(session) }
                    WatchSendResult.Failed(error.message ?: "Transfer send failed")
                }
            }
        }
    }

    override suspend fun cancelTransfer(bookId: BookId) {
        val active = _activeTransfers.value[bookId] ?: return
        relay.unregister(active.transferId)
        messageHandler.removeTransferIfMatches(bookId, active.transferId)
        val session = ensureConnected() ?: return
        try {
            writeLock.withLock {
                session.writeMessage(WatchWireMessage.CancelTransfer(active.transferId, bookId.value))
            }
        } catch (_: IOException) {
            sessionLock.withLock { disconnectLocked(session) }
        }
    }

    override suspend fun removeFromWatch(bookId: BookId) {
        val profileId = activeProfileId() ?: return
        val session = ensureConnected() ?: return
        try {
            writeLock.withLock { session.writeMessage(WatchWireMessage.RemoveBook(profileId, bookId.value)) }
            _booksOnWatch.update { books ->
                books.filterNot { it.profileId == profileId && it.bookId == bookId.value }
            }
        } catch (_: IOException) {
            sessionLock.withLock { disconnectLocked(session) }
        }
    }

    override suspend fun syncNow() {
        val session = ensureConnected() ?: return
        try {
            writeLock.withLock { session.writeMessage(WatchWireMessage.RequestInventory) }
        } catch (_: IOException) {
            sessionLock.withLock { disconnectLocked(session) }
        }
    }

    /** Closes the active session and shuts down any ephemeral local relay. */
    fun close() {
        readerJob?.cancel()
        readerJob = null
        val previous = activeSession
        activeSession = null
        previous?.close()
        relay.shutdown()
        val deviceName = selectedDevice?.name ?: previous?.deviceName
        _connectionState.value = if (deviceName != null) {
            WatchConnectionState.Disconnected(deviceName)
        } else {
            WatchConnectionState.NoPairedWatch
        }
    }

    private suspend fun ensureConnected(): WatchTransportSession? = sessionLock.withLock {
        activeSession?.let { return@withLock it }
        refreshDiscovery()
        val device = selectedDevice ?: return@withLock null
        _connectionState.value = WatchConnectionState.Connecting(device.name)
        val session = try {
            transport.connect(device.address)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            _connectionState.value = WatchConnectionState.Disconnected(device.name)
            return@withLock null
        }
        installSessionLocked(session)
        try {
            writeLock.withLock {
                session.writeMessage(
                    WatchWireMessage.Hello(
                        protocolVersion = WatchProtocolVersion,
                        deviceName = phoneName,
                        appVersion = appVersion,
                        freeStorageBytes = 0L,
                    ),
                )
                session.writeMessage(WatchWireMessage.RequestInventory)
            }
        } catch (_: IOException) {
            disconnectLocked(session)
            return@withLock null
        }
        session
    }

    private fun installSessionLocked(session: WatchTransportSession) {
        readerJob?.cancel()
        activeSession?.close()
        activeSession = session
        _connectionState.value = WatchConnectionState.Connected(
            deviceName = session.deviceName,
            freeStorageBytes = 0L,
            usedStorageBytes = 0L,
        )
        readerJob = scope.launch {
            try {
                while (true) {
                    val message = session.readMessage() ?: break
                    messageHandler.handle(session, message)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: IOException) {
                // Connection dropped; handled cleanly in finally.
            } finally {
                sessionLock.withLock { disconnectLocked(session) }
            }
        }
    }

    private fun disconnectLocked(session: WatchTransportSession) {
        if (activeSession !== session) return
        activeSession = null
        session.close()
        val staleQueued = _activeTransfers.value.filterValues { it.status == WatchTransferStatus.Queued }
        staleQueued.forEach { (bookId, transfer) ->
            relay.unregister(transfer.transferId)
            messageHandler.removeTransferIfMatches(bookId, transfer.transferId)
        }
        val deviceName = selectedDevice?.name ?: session.deviceName
        _connectionState.value = WatchConnectionState.Disconnected(deviceName)
    }
}
