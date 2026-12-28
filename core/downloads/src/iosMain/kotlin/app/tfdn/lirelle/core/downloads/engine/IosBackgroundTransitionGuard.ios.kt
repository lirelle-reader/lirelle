package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.ids.platform.PlatformLock
import app.tfdn.lirelle.core.ids.platform.withLock
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

private const val BackgroundEventsMaxDelaySeconds = 20L

/**
 * Holds a short-lived iOS background execution assertion (`beginBackgroundTaskWithName`) while
 * `DownloadRunner` transitions between `NSURLSessionDownloadTask`s (planning formats, fetching
 * book metadata/manifests, or posting completion notices) so iOS does not suspend the app mid-step.
 */
internal interface BackgroundTransitionGuard {
    /** Starts a background execution window if one is not already active. */
    fun begin(onExpiring: () -> Unit = {})

    /** Ends the active background execution window, if any. */
    fun end()
}

internal object NoOpBackgroundTransitionGuard : BackgroundTransitionGuard {
    override fun begin(onExpiring: () -> Unit) = Unit
    override fun end() = Unit
}

internal class UiApplicationBackgroundTransitionGuard : BackgroundTransitionGuard {
    private val lock = PlatformLock()
    private var taskId: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid

    override fun begin(onExpiring: () -> Unit) {
        lock.withLock {
            if (taskId != UIBackgroundTaskInvalid) return
            var startedId: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid
            startedId = UIApplication.sharedApplication.beginBackgroundTaskWithName("LirelleDownloadTransition") {
                onExpiring()
                endMatching(startedId)
            }
            taskId = startedId
        }
    }

    override fun end() {
        val current = lock.withLock {
            taskId.also { taskId = UIBackgroundTaskInvalid }
        }
        if (current != UIBackgroundTaskInvalid) {
            UIApplication.sharedApplication.endBackgroundTask(current)
        }
    }

    private fun endMatching(expected: UIBackgroundTaskIdentifier) {
        val toEnd = lock.withLock {
            if (taskId == expected) {
                taskId = UIBackgroundTaskInvalid
                expected
            } else {
                UIBackgroundTaskInvalid
            }
        }
        if (toEnd != UIBackgroundTaskInvalid) {
            UIApplication.sharedApplication.endBackgroundTask(toEnd)
        }
    }
}

/**
 * Coordinates the iOS background URLSession completion handler with [BackgroundTransitionGuard] so
 * `DownloadRunner` has time to chain from one completed file/format to the next `NSURLSessionDownloadTask`
 * before iOS suspends the process.
 */
internal class BackgroundEventsCoordinator(
    private val guard: BackgroundTransitionGuard,
) {
    private val lock = PlatformLock()
    private var completionHandler: (() -> Unit)? = null
    private var eventsFinished = false
    private var queueActive = false

    fun registerCompletionHandler(handler: () -> Unit) {
        lock.withLock {
            completionHandler = handler
            eventsFinished = false
        }
        guard.begin { flushCompletion(force = true) }
    }

    fun onAppBackgrounded(hasActiveTransfer: Boolean) {
        val needsGuard = lock.withLock { queueActive && !hasActiveTransfer }
        if (needsGuard) {
            guard.begin { flushCompletion(force = true) }
        }
    }

    fun onQueueActiveChanged(active: Boolean) {
        val shouldFlush = lock.withLock {
            queueActive = active
            !active && eventsFinished
        }
        if (!active) {
            if (shouldFlush) flushCompletion(force = true)
            guard.end()
        }
    }

    fun onTaskResumed() {
        flushCompletion(force = false)
        guard.end()
    }

    fun onTaskCompleted() {
        guard.begin { flushCompletion(force = true) }
    }

    fun onDidFinishBackgroundEvents() {
        val hasHandler = lock.withLock {
            eventsFinished = true
            completionHandler != null
        }
        if (hasHandler) {
            val deadline = dispatch_time(DISPATCH_TIME_NOW, BackgroundEventsMaxDelaySeconds * NSEC_PER_SEC.toLong())
            dispatch_after(deadline, dispatch_get_main_queue()) {
                flushCompletion(force = true)
            }
        }
    }

    fun reset() {
        lock.withLock {
            eventsFinished = false
            completionHandler = null
        }
        guard.end()
    }

    private fun flushCompletion(force: Boolean) {
        val handler = lock.withLock {
            if (!force && !eventsFinished) return@withLock null
            eventsFinished = false
            completionHandler.also { completionHandler = null }
        }
        if (handler != null) dispatch_async(dispatch_get_main_queue(), handler)
    }
}
