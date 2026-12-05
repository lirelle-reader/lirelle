package app.tfdn.lirelle.core.audio.cast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class CastLoopCallbacks(
    val isClosed: () -> Boolean,
    val lastPongAtMs: () -> Long,
    val isPlaying: () -> Boolean,
    val transportId: () -> String?,
    val onIncoming: suspend (CastMessage) -> Unit,
    val onSendHeartbeat: suspend () -> Unit,
    val onPollStatus: suspend (String) -> Unit,
    val onConnectionLost: () -> Unit,
)

/** Background reader, heartbeat, and status-poll loops for [CastMediaController]. */
internal class CastControllerLoops(
    private val channel: CastChannel,
    private val scope: CoroutineScope,
    private val monotonicMs: () -> Long,
    private val timings: CastTimings,
    private val callbacks: CastLoopCallbacks,
) {
    private val jobs = mutableListOf<Job>()

    fun start() {
        jobs += scope.launch {
            runCatching {
                while (!callbacks.isClosed()) {
                    val msg = channel.receive() ?: break
                    callbacks.onIncoming(msg)
                }
            }
            callbacks.onConnectionLost()
        }
        jobs += scope.launch {
            while (!callbacks.isClosed() && scope.isActive) {
                delay(timings.heartbeatIntervalMs)
                val stale = monotonicMs() - callbacks.lastPongAtMs() > timings.heartbeatTimeoutMs
                val pingFailed = stale || runCatching { callbacks.onSendHeartbeat() }.isFailure
                if (pingFailed) {
                    callbacks.onConnectionLost()
                    return@launch
                }
            }
        }
        jobs += scope.launch {
            while (!callbacks.isClosed() && scope.isActive) {
                delay(timings.statusPollIntervalMs)
                val dest = callbacks.transportId() ?: continue
                if (callbacks.isPlaying()) runCatching { callbacks.onPollStatus(dest) }
            }
        }
    }

    fun cancelAll() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }
}
