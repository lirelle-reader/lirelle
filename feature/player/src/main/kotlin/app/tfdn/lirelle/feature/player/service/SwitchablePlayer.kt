@file:OptIn(UnstableApi::class)

package app.tfdn.lirelle.feature.player.service

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val MinPauseDelayMs = 100L
private const val MaxPausePollMs = 500L
private const val MinCastSpeed = 0.5f

/**
 * A [Player] that switches seamlessly between the local [local] ExoPlayer and a remote [CastV2Player]
 * while keeping a single stable reference for [BookNavigator], [ChapterPlayer], [BookSession], and [SleepDriver].
 */
class SwitchablePlayer(val local: Player) : ForwardingSimpleBasePlayer(local) {
    /** True while delegated to a remote Cast player rather than [local]. */
    val isRemote: Boolean get() = player !== local

    /** Swaps the active delegate to [target] and notifies all listeners of the updated state. */
    fun switchTo(target: Player) {
        if (player === target) return
        setPlayer(target)
    }

    /** Restores delegation to [local]. */
    fun switchToLocal() = switchTo(local)
}

/**
 * [ExactPause] that delegates to [local] during on-device playback and [remote] while casting.
 */
class SwitchableExactPause(
    private val local: ExactPause,
    private val remote: ExactPause,
    private val isRemote: () -> Boolean,
) : ExactPause {
    override fun at(bookTimeMs: Long, action: () -> Unit) {
        cancel()
        if (isRemote()) remote.at(bookTimeMs, action) else local.at(bookTimeMs, action)
    }

    override fun cancel() {
        local.cancel()
        remote.cancel()
    }
}

/**
 * Lightweight coroutine-based [ExactPause] used while casting (where ExoPlayer's `PlayerMessage` does not run).
 */
class CastExactPause(
    private val navigator: BookNavigator,
    private val engine: Player,
    private val scope: CoroutineScope,
) : ExactPause {
    private var job: Job? = null
    private var plannedAt: Long? = null

    override fun at(bookTimeMs: Long, action: () -> Unit) {
        if (plannedAt == bookTimeMs && job?.isActive == true) return
        cancel()
        if (navigator.bookTimeMs() == null) return
        plannedAt = bookTimeMs
        job = scope.launch {
            // Re-check playback state and live position so pausing or buffering never consumes the timer early.
            while (isActive) {
                val now = navigator.bookTimeMs()
                val remainingBookMs = if (now != null && engine.isPlaying) bookTimeMs - now else null
                if (remainingBookMs != null && remainingBookMs <= 0L) break
                val waitMs = if (remainingBookMs == null) {
                    MaxPausePollMs
                } else {
                    val speed = engine.playbackParameters.speed.coerceAtLeast(MinCastSpeed)
                    (remainingBookMs / speed).toLong().coerceIn(MinPauseDelayMs, MaxPausePollMs)
                }
                delay(waitMs)
            }
            plannedAt = null
            action()
        }
    }

    override fun cancel() {
        job?.cancel()
        job = null
        plannedAt = null
    }
}
