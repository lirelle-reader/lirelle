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
    private var cycleId = 0L

    fun registerCompletionHandler(handler: () -> Unit) {
        val currentCycle = lock.withLock {
            cycleId++
            completionHandler = handler
            eventsFinished = false
            cycleId
        }
        guard.begin { flushCompletion(force = true, expectedCycle = currentCycle) }
    }

    fun onAppBackgrounded(hasActiveTransfer: Boolean) {
        val needsGuard = lock.withLock { queueActive && !hasActiveTransfer }
        if (needsGuard) {
            val currentCycle = lock.withLock { cycleId }
            guard.begin { flushCompletion(force = true, expectedCycle = currentCycle) }
        }
    }

    fun onQueueActiveChanged(active: Boolean) {
        val (shouldFlush, currentCycle) = lock.withLock {
            queueActive = active
            (!active && eventsFinished) to cycleId
        }
        if (!active) {
            if (shouldFlush) flushCompletion(force = true, expectedCycle = currentCycle)
            guard.end()
        }
    }

    fun onTaskResumed() {
        flushCompletion(force = false, expectedCycle = null)
        guard.end()
    }

    fun onTaskCompleted() {
        val currentCycle = lock.withLock { cycleId }
        guard.begin { flushCompletion(force = true, expectedCycle = currentCycle) }
    }

    fun onDidFinishBackgroundEvents() {
        val (hasHandler, currentCycle) = lock.withLock {
            eventsFinished = true
            (completionHandler != null) to cycleId
        }
        if (hasHandler) {
            val deadline = dispatch_time(DISPATCH_TIME_NOW, BackgroundEventsMaxDelaySeconds * NSEC_PER_SEC.toLong())
            dispatch_after(deadline, dispatch_get_main_queue()) {
                flushCompletion(force = true, expectedCycle = currentCycle)
            }
        }
    }

    fun reset() {
        lock.withLock {
            cycleId++
            eventsFinished = false
            completionHandler = null
        }
        guard.end()
    }

    private fun flushCompletion(force: Boolean, expectedCycle: Long?) {
        val handler = lock.withLock {
            if (expectedCycle != null && expectedCycle != cycleId) return@withLock null
            if (!force && !eventsFinished) return@withLock null
            eventsFinished = false
            completionHandler.also { completionHandler = null }
        }
        if (handler != null) dispatch_async(dispatch_get_main_queue(), handler)
    }
}

internal fun IosBackgroundDownloadSession.clearCompletedKey(key: TaskMatchKey) {
    lock.withLock { completedByKey.remove(key) }
}

internal suspend fun IosBackgroundDownloadSession.enqueueDownloadBatch(specs: List<DownloadTransferSpec>) {
    if (specs.isEmpty()) return
    val session = ensureSession()
    val existingKeys = activeTaskKeys(session)
    specs.forEach { spec ->
        if (spec.metadata.key !in existingKeys) {
            val task = createDownloadTask(session, spec)
            lock.withLock { specsByTask[task.taskIdentifier] = spec }
            task.resume()
        }
    }
}
