package app.tfdn.lirelle.core.audio.cast

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.io.IOException
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement

private const val DefaultSenderId = "sender-lirelle"
private const val HeartbeatIntervalMs = 5_000L
private const val HeartbeatTimeoutMs = 15_000L
private const val StatusPollIntervalMs = 5_000L
private const val LaunchTimeoutMs = 10_000L
private const val LoadSettleMs = 5_000L

/** Timing parameters for [CastMediaController] background loops. */
data class CastTimings(
    val heartbeatIntervalMs: Long = HeartbeatIntervalMs,
    val heartbeatTimeoutMs: Long = HeartbeatTimeoutMs,
    val statusPollIntervalMs: Long = StatusPollIntervalMs,
)

/**
 * High-level CastV2 media session controller over a [CastChannel].
 *
 * Connects to `receiver-0`, launches the Default Media Receiver (`CC1AD845`), keeps the channel alive with
 * heartbeats, and maps receiver/media status updates into [state].
 */
@OptIn(ExperimentalAtomicApi::class)
class CastMediaController(
    private val channel: CastChannel,
    private val scope: CoroutineScope,
    private val monotonicMs: () -> Long,
    private val onDisconnected: () -> Unit = {},
    private val timings: CastTimings = CastTimings(),
) : Closeable {
    private val _state = MutableStateFlow(CastSessionState())
    val state: StateFlow<CastSessionState> = _state.asStateFlow()

    private val requestIds = AtomicInt(1)
    private var runner: CastControllerLoops? = null

    @Volatile private var transportId: String? = null
    @Volatile private var mediaSessionId: Long? = null
    @Volatile private var lastPongAtMs: Long = 0L
    @Volatile private var closed: Boolean = false
    @Volatile private var launchReady: CompletableDeferred<String>? = null

    private var loadedTracks: List<CastTrack> = emptyList()
    private var usingQueueLoad: Boolean = false
    private var queueItemIds: List<Int> = emptyList()
    private var desiredSpeed: Float = 1f
    private val loadGate = PendingLoadGate()

    /** Connects to the CastV2 receiver and launches the Default Media Receiver (`CC1AD845`). */
    suspend fun connect() {
        channel.connect()
        lastPongAtMs = monotonicMs()
        val deferred = CompletableDeferred<String>()
        launchReady = deferred
        val notifyDisconnect = {
            val wasClosed = closed
            close()
            if (!wasClosed) onDisconnected()
        }
        val handlers = InboundHandlers(
            onPong = { lastPongAtMs = monotonicMs() },
            onReceiver = { status ->
                status.appTransportId?.let { launchReady?.complete(it) }
                _state.update { cur ->
                    cur.copy(volume = status.volumeLevel ?: cur.volume, muted = status.volumeMuted ?: cur.muted)
                }
            },
            onMedia = { status ->
                if (loadGate.accept(status, monotonicMs())) {
                    mediaSessionId = status.mediaSessionId
                    loadGate.flush(status, channel, transportId, requestIds)
                    if (status.queueItemIds.isNotEmpty()) queueItemIds = status.queueItemIds
                    val queue = CastQueueSnapshot(loadedTracks.size, usingQueueLoad, queueItemIds)
                    val shouldAdvance = applyCastMediaStatus(status, queue, monotonicMs(), _state)
                    if (shouldAdvance) jumpToItem(_state.value.currentItemIndex + 1, 0L, autoplay = true)
                }
            },
            onClose = notifyDisconnect,
        )
        val callbacks = CastLoopCallbacks(
            isClosed = { closed },
            lastPongAtMs = { lastPongAtMs },
            isPlaying = { _state.value.mediaState == CastMediaState.Playing },
            transportId = { transportId },
            onIncoming = { msg -> dispatchCastInbound(msg, channel, handlers) },
            onSendHeartbeat = { sendCastString(channel, ReceiverDestinationId, NamespaceHeartbeat, PingPayload) },
            onPollStatus = { dest ->
                val payload = CastProtocol.getStatusPayload(requestIds.fetchAndIncrement())
                sendCastString(channel, dest, NamespaceMedia, payload)
            },
            onConnectionLost = notifyDisconnect,
        )
        runner = CastControllerLoops(channel, scope, monotonicMs, timings, callbacks).also { it.start() }

        val appTransportId = launchDefaultReceiver(channel, requestIds, deferred, onFailure = ::close)
        transportId = appTransportId
        sendCastString(channel, appTransportId, NamespaceConnection, ConnectPayload)
        _state.update { it.copy(connected = true) }
    }

    /** Loads one or more tracks starting at [spec.startIndex] and [spec.startPositionMs]. */
    suspend fun load(spec: CastLoadSpec) {
        if (spec.tracks.isEmpty()) return
        val dest = transportId ?: throw IOException("Cast receiver not launched")
        loadedTracks = spec.tracks
        queueItemIds = emptyList()
        desiredSpeed = spec.playbackRate.coerceIn(CastMinPlaybackRate, CastMaxPlaybackRate)
        val safeIndex = spec.startIndex.coerceIn(0, spec.tracks.lastIndex)
        usingQueueLoad = CastProtocol.shouldUseQueueLoad(spec.tracks)
        val payload = if (usingQueueLoad) {
            CastProtocol.queueLoadPayload(requestIds.fetchAndIncrement(), spec)
        } else {
            CastProtocol.loadSinglePayload(requestIds.fetchAndIncrement(), spec.tracks[safeIndex], spec)
        }
        _state.update {
            it.copy(
                mediaState = CastMediaState.Buffering,
                idleReason = CastIdleReason.None,
                currentItemIndex = safeIndex,
                positionMs = spec.startPositionMs.coerceAtLeast(0L),
                positionUpdatedAtMs = monotonicMs(),
                playbackRate = desiredSpeed,
            )
        }
        loadGate.markLoadSent(mediaSessionId, monotonicMs())
        // QUEUE_LOAD carries no playback rate: apply it once the receiver reports the new media session.
        if (usingQueueLoad && desiredSpeed != 1f) loadGate.pendingRate = desiredSpeed
        sendCastString(channel, dest, NamespaceMedia, payload)
    }

    suspend fun play() {
        if (loadGate.inFlight || mediaSessionId == null) {
            loadGate.pendingPlay = true
            return
        }
        sendMediaCommand(channel, transportId, mediaSessionId, requestIds, "PLAY")
    }

    suspend fun pause() {
        if (loadGate.inFlight || mediaSessionId == null) {
            loadGate.pendingPlay = false
            return
        }
        sendMediaCommand(channel, transportId, mediaSessionId, requestIds, "PAUSE")
    }

    suspend fun stopMedia() {
        runCatching { sendMediaCommand(channel, transportId, mediaSessionId, requestIds, "STOP") }
    }

    suspend fun seek(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _state.update { it.copy(positionMs = clamped, positionUpdatedAtMs = monotonicMs()) }
        if (loadGate.inFlight) {
            loadGate.pendingSeekMs = clamped
            return
        }
        val dest = transportId ?: return
        val sessionId = mediaSessionId ?: return
        val payload = CastProtocol.seekPayload(requestIds.fetchAndIncrement(), sessionId, clamped)
        sendCastString(channel, dest, NamespaceMedia, payload)
    }

    suspend fun jumpToItem(index: Int, positionMs: Long, autoplay: Boolean) {
        val track = loadedTracks.getOrNull(index) ?: return
        val dest = transportId ?: return
        val sessionId = mediaSessionId
        val queueItemId = queueItemIds.getOrNull(index)
        val canQueueJump = usingQueueLoad && !loadGate.inFlight
        if (canQueueJump && sessionId != null && queueItemId != null) {
            val payload = CastProtocol.queueJumpPayload(requestIds.fetchAndIncrement(), sessionId, queueItemId)
            sendCastString(channel, dest, NamespaceMedia, payload)
            if (positionMs > 0L) seek(positionMs)
        } else {
            // Single-file LOAD: from now on this controller advances files itself when each one finishes.
            usingQueueLoad = false
            queueItemIds = emptyList()
            val spec = CastLoadSpec(loadedTracks, index, positionMs, desiredSpeed, autoplay)
            val payload = CastProtocol.loadSinglePayload(requestIds.fetchAndIncrement(), track, spec)
            _state.update {
                it.copy(
                    mediaState = CastMediaState.Buffering,
                    idleReason = CastIdleReason.None,
                    currentItemIndex = index,
                    positionMs = positionMs.coerceAtLeast(0L),
                    positionUpdatedAtMs = monotonicMs(),
                )
            }
            loadGate.markLoadSent(mediaSessionId, monotonicMs())
            sendCastString(channel, dest, NamespaceMedia, payload)
        }
    }

    suspend fun setPlaybackRate(rate: Float) {
        val clamped = rate.coerceIn(CastMinPlaybackRate, CastMaxPlaybackRate)
        desiredSpeed = clamped
        if (loadGate.inFlight || mediaSessionId == null) {
            loadGate.pendingRate = clamped
            return
        }
        val dest = transportId ?: return
        val sessionId = mediaSessionId ?: return
        val payload = CastProtocol.setPlaybackRatePayload(requestIds.fetchAndIncrement(), sessionId, clamped)
        sendCastString(channel, dest, NamespaceMedia, payload)
    }

    suspend fun setVolume(level: Float? = null, muted: Boolean? = null) {
        val clamped = level?.coerceIn(0f, 1f)
        _state.update { cur -> cur.copy(volume = clamped ?: cur.volume, muted = muted ?: cur.muted) }
        val payload = CastProtocol.setVolumePayload(requestIds.fetchAndIncrement(), clamped, muted)
        sendCastString(channel, ReceiverDestinationId, NamespaceReceiver, payload)
    }

    override fun close() {
        if (closed) return
        closed = true
        runner?.cancelAll()
        runner = null
        launchReady?.cancel()
        runCatching { channel.close() }
        _state.update { it.copy(connected = false) }
    }
}

/**
 * Tracks an in-flight LOAD/QUEUE_LOAD so stale statuses of the previous session are dropped and commands issued
 * before the new media session exists are sent as soon as it arrives.
 */
@OptIn(ExperimentalAtomicApi::class)
private class PendingLoadGate {
    var inFlight: Boolean = false
        private set
    private var preLoadSessionId: Long? = null
    private var loadSentAtMs: Long = 0L
    var pendingPlay: Boolean? = null
    var pendingRate: Float? = null
    var pendingSeekMs: Long? = null

    fun markLoadSent(previousSessionId: Long?, nowMs: Long) {
        preLoadSessionId = previousSessionId
        inFlight = true
        loadSentAtMs = nowMs
        pendingPlay = null
        pendingSeekMs = null
    }

    fun accept(status: MediaStatus, nowMs: Long): Boolean {
        if (!inFlight) return true
        val fresh = status.mediaSessionId != preLoadSessionId || nowMs - loadSentAtMs >= LoadSettleMs
        if (!fresh) return false
        inFlight = false
        return true
    }

    suspend fun flush(
        status: MediaStatus,
        channel: CastChannel,
        transportId: String?,
        requestIds: AtomicInt,
    ) {
        val dest = transportId ?: return
        val sessionId = status.mediaSessionId
        pendingRate?.let { rate ->
            pendingRate = null
            if (status.playbackRate != rate) {
                val payload = CastProtocol.setPlaybackRatePayload(requestIds.fetchAndIncrement(), sessionId, rate)
                sendCastString(channel, dest, NamespaceMedia, payload)
            }
        }
        pendingSeekMs?.let { pos ->
            pendingSeekMs = null
            val payload = CastProtocol.seekPayload(requestIds.fetchAndIncrement(), sessionId, pos)
            sendCastString(channel, dest, NamespaceMedia, payload)
        }
        pendingPlay?.let { play ->
            pendingPlay = null
            val target = if (play) CastMediaState.Playing else CastMediaState.Paused
            if (status.playerState != target) {
                val type = if (play) "PLAY" else "PAUSE"
                val payload = CastProtocol.mediaActionPayload(requestIds.fetchAndIncrement(), sessionId, type)
                sendCastString(channel, dest, NamespaceMedia, payload)
            }
        }
    }
}

@OptIn(ExperimentalAtomicApi::class)
private suspend fun launchDefaultReceiver(
    channel: CastChannel,
    requestIds: AtomicInt,
    deferred: CompletableDeferred<String>,
    onFailure: () -> Unit,
): String {
    sendCastString(channel, ReceiverDestinationId, NamespaceConnection, ConnectPayload)
    val payload = CastProtocol.launchPayload(requestIds.fetchAndIncrement())
    sendCastString(channel, ReceiverDestinationId, NamespaceReceiver, payload)
    return try {
        withTimeout(LaunchTimeoutMs) { deferred.await() }
    } catch (e: TimeoutCancellationException) {
        onFailure()
        throw IOException("Timed out launching Default Media Receiver", e)
    } catch (e: IOException) {
        onFailure()
        throw e
    }
}

private class InboundHandlers(
    val onPong: () -> Unit,
    val onReceiver: (ReceiverStatus) -> Unit,
    val onMedia: suspend (MediaStatus) -> Unit,
    val onClose: () -> Unit,
)

private suspend fun dispatchCastInbound(msg: CastMessage, channel: CastChannel, handlers: InboundHandlers) {
    val payload = msg.payloadUtf8 ?: return
    when (msg.namespace) {
        NamespaceHeartbeat -> when (parseCastMessageType(payload)) {
            "PING" -> runCatching { sendCastString(channel, ReceiverDestinationId, NamespaceHeartbeat, PongPayload) }
            "PONG" -> handlers.onPong()
        }
        NamespaceReceiver -> parseReceiverStatus(payload)?.let(handlers.onReceiver)
        NamespaceMedia -> parseMediaStatus(payload)?.let { handlers.onMedia(it) }
        NamespaceConnection -> if (parseCastMessageType(payload) == "CLOSE") handlers.onClose()
    }
}

private class CastQueueSnapshot(
    val trackCount: Int,
    val usingQueueLoad: Boolean,
    val itemIds: List<Int>,
)

private fun applyCastMediaStatus(
    status: MediaStatus,
    queue: CastQueueSnapshot,
    nowMs: Long,
    state: MutableStateFlow<CastSessionState>,
): Boolean {
    val maxIdx = (queue.trackCount - 1).coerceAtLeast(0)
    val itemIndex = status.currentItemId?.let { id ->
        val mapped = queue.itemIds.indexOf(id)
        if (mapped >= 0) mapped else (id - 1).coerceIn(0, maxIdx)
    } ?: state.value.currentItemIndex
    val finished = status.playerState == CastMediaState.Idle && status.idleReason == CastIdleReason.Finished
    if (!queue.usingQueueLoad && finished && state.value.currentItemIndex + 1 < queue.trackCount) return true
    val trustZeroTime = status.playerState == CastMediaState.Playing || status.playerState == CastMediaState.Paused
    state.update { cur ->
        val nextPosition = if (status.currentTimeMs > 0L || trustZeroTime) status.currentTimeMs else cur.positionMs
        cur.copy(
            mediaState = status.playerState,
            idleReason = status.idleReason,
            currentItemIndex = itemIndex,
            positionMs = nextPosition,
            positionUpdatedAtMs = nowMs,
            playbackRate = status.playbackRate,
        )
    }
    return false
}

@OptIn(ExperimentalAtomicApi::class)
private suspend fun sendMediaCommand(
    channel: CastChannel,
    transportId: String?,
    mediaSessionId: Long?,
    requestIds: AtomicInt,
    type: String,
) {
    val dest = transportId ?: return
    val sessionId = mediaSessionId ?: return
    val payload = CastProtocol.mediaActionPayload(requestIds.fetchAndIncrement(), sessionId, type)
    sendCastString(channel, dest, NamespaceMedia, payload)
}

private suspend fun sendCastString(channel: CastChannel, destinationId: String, namespace: String, payload: String) {
    channel.send(CastMessage(DefaultSenderId, destinationId, namespace, payloadUtf8 = payload))
}
