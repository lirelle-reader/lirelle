@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.downloads.store.fileSize
import app.tfdn.lirelle.core.downloads.store.isRegularFile
import app.tfdn.lirelle.core.ids.platform.PlatformLock
import app.tfdn.lirelle.core.ids.platform.withLock
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.session.PlatformFileSystem
import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDownloadDelegateProtocol
import platform.Foundation.NSURLSessionDownloadTask
import platform.Foundation.NSURLSessionDownloadTaskResumeData
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionTaskStateCanceling
import platform.Foundation.NSURLSessionTaskStateRunning
import platform.Foundation.NSURLSessionTaskStateSuspended
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Shared background URLSession identifier used by Lirelle on iOS. */
const val BackgroundDownloadSessionId = "app.tfdn.lirelle.downloads.background"

private val MetadataJson = Json { ignoreUnknownKeys = true }

/**
 * Compact task descriptor persisted by `nsurlsessiond` in `NSURLSessionTask.taskDescription`
 * so completed or in-flight background downloads can be reconciled after a cold app relaunch.
 */
@Serializable
internal data class BackgroundTaskMetadata(
    val profileId: String,
    val targetPath: String,
    val partPath: String,
    val version: String?,
    val expectedBytes: Long?,
    val fileKind: String,
    val fromBytes: Long,
    val resumable: Boolean,
    val usedResumeData: Boolean = false,
    val batchKey: String = "",
) {
    val key: TaskMatchKey get() = TaskMatchKey(profileId, targetPath, version)
    val kind: FileKind? get() = FileKind.entries.firstOrNull { it.name == fileKind }
}

internal data class TaskMatchKey(
    val profileId: String,
    val targetPath: String,
    val version: String?,
)

internal data class DownloadTransferSpec(
    val request: NSURLRequest,
    val metadata: BackgroundTaskMetadata,
    val resumeData: NSData?,
    val fileSystem: FileSystem,
    val folders: DownloadFolders,
    val refusals: IosDownloadRefusals,
    val freeBytes: () -> Long,
    val nowMillis: () -> Long,
    val onProgress: (Long) -> Unit,
)

internal data class DownloadAttemptResult(val result: FetchResult, val statusCode: Int)

internal fun encodeTaskMetadata(metadata: BackgroundTaskMetadata): String =
    MetadataJson.encodeToString(metadata)

internal fun decodeTaskMetadata(raw: String?): BackgroundTaskMetadata? =
    raw?.let { runCatching { MetadataJson.decodeFromString<BackgroundTaskMetadata>(it) }.getOrNull() }

/**
 * Process-wide owner of the single background `NSURLSession` and its `NSURLSessionDownloadDelegate`.
 */
class IosBackgroundDownloadSession internal constructor(
    val identifier: String = BackgroundDownloadSessionId,
    private val configurationProvider: () -> NSURLSessionConfiguration = {
        backgroundUrlSessionConfiguration(identifier)
    },
    private val defaultFileSystem: FileSystem = PlatformFileSystem,
    private val defaultFreeBytes: () -> Long = { Long.MAX_VALUE },
    private val defaultRefusals: IosDownloadRefusals = DefaultIosDownloadRefusals,
    private val transitionGuard: BackgroundTransitionGuard = NoOpBackgroundTransitionGuard,
) {
    internal val lock = PlatformLock()
    private val activeTransfers = mutableMapOf<ULong, ActiveTransfer>()
    internal val specsByTask = mutableMapOf<ULong, DownloadTransferSpec>()
    private val pendingOutcomes = mutableMapOf<ULong, DownloadAttemptResult>()
    internal val completedByKey = mutableMapOf<TaskMatchKey, DownloadAttemptResult>()
    private val cancelledProfiles = mutableSetOf<String>()
    internal val events = BackgroundEventsCoordinator(transitionGuard)
    private var sessionInstance: NSURLSession? = null

    private val delegate = DownloadSessionDelegate(this)
    private val delegateQueue = NSOperationQueue().apply {
        maxConcurrentOperationCount = 1
    }

    /** Ensures the underlying `NSURLSession` is created and ready to receive system events. */
    fun ensureSession(): NSURLSession = lock.withLock {
        sessionInstance ?: NSURLSession.sessionWithConfiguration(
            configuration = configurationProvider(),
            delegate = delegate,
            delegateQueue = delegateQueue,
        ).also { sessionInstance = it }
    }

    /**
     * Registers the system completion handler delivered to
     * `application(_:handleEventsForBackgroundURLSession:completionHandler:)`.
     */
    fun registerBackgroundEventsCompletionHandler(
        sessionIdentifier: String,
        completionHandler: () -> Unit,
    ) {
        if (sessionIdentifier != identifier) {
            dispatch_async(dispatch_get_main_queue(), completionHandler)
            return
        }
        events.registerCompletionHandler(completionHandler)
        ensureSession()
    }

    /**
     * Called when the app moves to the background: holds a short background execution window only
     * if the download queue is active and currently planning/transitioning outside a running download task.
     */
    fun onAppBackgrounded() {
        events.onAppBackgrounded(hasActiveTransfer = lock.withLock { activeTransfers.isNotEmpty() })
    }

    /** Updates whether the active profile's download queue has an active download. */
    fun onQueueActiveChanged(active: Boolean) {
        events.onQueueActiveChanged(active)
    }

    /** Cancels active tasks belonging to [profileId] (when closing) or to [batchKey] (when a batch stops). */
    fun cancelTasks(profileId: String? = null, batchKey: String? = null) {
        val currentSession = lock.withLock {
            if (profileId != null) {
                cancelledProfiles += profileId
                completedByKey.keys.removeAll { it.profileId == profileId }
            }
            sessionInstance
        } ?: return
        currentSession.getTasksWithCompletionHandler { _, _, downloadTasks ->
            downloadTasks.orEmpty()
                .filterIsInstance<NSURLSessionDownloadTask>()
                .filter { task ->
                    val meta = decodeTaskMetadata(task.taskDescription)
                    (profileId != null && meta?.profileId == profileId) ||
                        (batchKey != null && meta?.batchKey == batchKey)
                }
                .forEach { it.cancel() }
        }
    }

    /** Executes or reattaches to a `NSURLSessionDownloadTask` for [spec]. */
    internal suspend fun download(spec: DownloadTransferSpec): DownloadAttemptResult {
        lock.withLock { cancelledProfiles.remove(spec.metadata.profileId) }
        consumeValidCompleted(this, spec)?.let { return it }
        val session = ensureSession()
        val existing = findMatchingTask(session, spec.metadata.key)
        consumeValidCompleted(this, spec)?.let { return it }
        return suspendCancellableCoroutine { continuation ->
            val tracker = ProgressTracker(spec.nowMillis, spec.onProgress)
            val transfer = ActiveTransfer(spec, tracker) { outcome ->
                if (continuation.isActive) continuation.resume(outcome)
            }
            val task = existing ?: createDownloadTask(session, spec)
            val taskId = task.taskIdentifier
            val alreadyFinished = lock.withLock {
                pendingOutcomes.remove(taskId).also { finished ->
                    if (finished != null) {
                        completedByKey.remove(spec.metadata.key)
                    } else {
                        activeTransfers[taskId] = transfer
                        specsByTask[taskId] = spec
                    }
                }
            }
            if (alreadyFinished != null) {
                if (continuation.isActive) continuation.resume(alreadyFinished)
                return@suspendCancellableCoroutine
            }

            continuation.invokeOnCancellation {
                lock.withLock { activeTransfers.remove(taskId) }
                val profileCancelled = lock.withLock { spec.metadata.profileId in cancelledProfiles }
                cancelDownloadTask(task, spec, profileCancelled)
            }
            if (existing == null) task.resume()
            events.onTaskResumed()
        }
    }

    /** Invalidates the session; intended for unit tests only. */
    internal fun invalidateForTest() {
        val session = lock.withLock {
            val existing = sessionInstance
            sessionInstance = null
            activeTransfers.clear()
            specsByTask.clear()
            pendingOutcomes.clear()
            completedByKey.clear()
            existing
        }
        events.reset()
        session?.invalidateAndCancel()
    }

    internal fun onWriteData(task: NSURLSessionDownloadTask, totalBytesWritten: Long) {
        val transfer = lock.withLock { activeTransfers[task.taskIdentifier] } ?: return
        val reported = if (transfer.spec.metadata.usedResumeData) {
            totalBytesWritten
        } else {
            transfer.spec.metadata.fromBytes + totalBytesWritten
        }
        transfer.progress.received(reported)
    }

    internal fun onFinishDownloading(task: NSURLSessionDownloadTask, location: NSURL) = autoreleasepool {
        val (transfer, retainedSpec) = lock.withLock {
            activeTransfers[task.taskIdentifier] to specsByTask[task.taskIdentifier]
        }
        val spec = transfer?.spec ?: retainedSpec
        val meta = spec?.metadata ?: decodeTaskMetadata(task.taskDescription) ?: return@autoreleasepool
        val fileSystem = spec?.fileSystem ?: defaultFileSystem
        val outcome = processDownloadedTempFile(
            task = task,
            location = location,
            meta = meta,
            fileSystem = fileSystem,
            folders = spec?.folders,
            refusals = spec?.refusals ?: defaultRefusals,
            freeBytes = spec?.freeBytes ?: defaultFreeBytes,
        )
        if (outcome.result == FetchResult.Done) {
            transfer?.spec?.onProgress?.invoke(fileSystem.fileSize(meta.targetPath.toPath()))
        }
        lock.withLock { pendingOutcomes[task.taskIdentifier] = outcome }
    }

    internal fun onTaskCompleted(task: NSURLSessionTask, error: NSError?) = autoreleasepool {
        val taskId = task.taskIdentifier
        val snapshot = lock.withLock {
            TaskCompletionSnapshot(
                spec = activeTransfers[taskId]?.spec ?: specsByTask[taskId],
                recorded = pendingOutcomes[taskId],
                cancelled = cancelledProfiles.toSet(),
            )
        }
        val meta = snapshot.spec?.metadata ?: decodeTaskMetadata(task.taskDescription)
        val outcome = resolveTaskOutcome(task, error, snapshot, meta, defaultFileSystem)

        // Keep the app awake long enough for DownloadRunner to plan and enqueue the next file
        // (or finish the queue and post the completion notification) before iOS suspends it.
        events.onTaskCompleted()

        // Atomic handoff under the same lock as download(): either deliver to an attached caller
        // or retain the terminal outcome for a caller that is about to reattach to this task.
        val recipient = lock.withLock {
            specsByTask.remove(taskId)
            val attached = activeTransfers.remove(taskId)
            if (attached != null) {
                pendingOutcomes.remove(taskId)
            } else {
                pendingOutcomes[taskId] = outcome
                if (meta != null) completedByKey[meta.key] = outcome
            }
            attached
        }
        recipient?.onComplete?.invoke(outcome)
    }
}

private data class TaskCompletionSnapshot(
    val spec: DownloadTransferSpec?,
    val recorded: DownloadAttemptResult?,
    val cancelled: Set<String>,
)

private fun resolveTaskOutcome(
    task: NSURLSessionTask,
    error: NSError?,
    snapshot: TaskCompletionSnapshot,
    meta: BackgroundTaskMetadata?,
    defaultFileSystem: FileSystem,
): DownloadAttemptResult {
    val recorded = snapshot.recorded
    val fileSystem = snapshot.spec?.fileSystem ?: defaultFileSystem
    return when {
        recorded != null && (error == null || recorded.result is FetchResult.Refused) -> recorded
        error != null -> {
            val profileCancelled = meta != null && meta.profileId in snapshot.cancelled
            buildTaskErrorResult(task, error, meta, fileSystem, snapshot.spec?.folders, profileCancelled)
        }
        recorded != null -> recorded
        else -> DownloadAttemptResult(
            result = FetchResult.Cut(
                meta?.partPath?.let { fileSystem.fileSize(it.toPath()) } ?: 0L,
                ApiError.Unexpected,
            ),
            statusCode = 0,
        )
    }
}

private class ActiveTransfer(
    val spec: DownloadTransferSpec,
    val progress: ProgressTracker,
    val onComplete: (DownloadAttemptResult) -> Unit,
)

private class DownloadSessionDelegate(
    private val host: IosBackgroundDownloadSession,
) : NSObject(),
    NSURLSessionDownloadDelegateProtocol {

    override fun URLSession(
        session: NSURLSession,
        downloadTask: NSURLSessionDownloadTask,
        didWriteData: Long,
        totalBytesWritten: Long,
        totalBytesExpectedToWrite: Long,
    ) {
        host.onWriteData(downloadTask, totalBytesWritten)
    }

    override fun URLSession(
        session: NSURLSession,
        downloadTask: NSURLSessionDownloadTask,
        didFinishDownloadingToURL: NSURL,
    ) {
        host.onFinishDownloading(downloadTask, didFinishDownloadingToURL)
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didCompleteWithError: NSError?,
    ) {
        host.onTaskCompleted(task, didCompleteWithError)
    }

    override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
        host.events.onDidFinishBackgroundEvents()
    }
}

internal fun createDownloadTask(
    session: NSURLSession,
    spec: DownloadTransferSpec,
): NSURLSessionDownloadTask {
    val task = if (spec.resumeData != null) {
        session.downloadTaskWithResumeData(spec.resumeData)
    } else {
        session.downloadTaskWithRequest(spec.request)
    }
    task.taskDescription = encodeTaskMetadata(spec.metadata)
    return task
}

private fun cancelDownloadTask(
    task: NSURLSessionDownloadTask,
    spec: DownloadTransferSpec,
    profileCancelled: Boolean,
) {
    if (!profileCancelled && spec.metadata.resumable) {
        task.cancelByProducingResumeData { resumeData ->
            if (resumeData != null) {
                saveResumeData(spec.fileSystem, spec.folders, spec.metadata, resumeData)
            }
        }
    } else {
        task.cancel()
    }
}

private fun consumeValidCompleted(
    session: IosBackgroundDownloadSession,
    spec: DownloadTransferSpec,
): DownloadAttemptResult? {
    val cached = session.lock.withLock { session.completedByKey.remove(spec.metadata.key) } ?: return null
    if (cached.result == FetchResult.Done &&
        !spec.fileSystem.isRegularFile(spec.metadata.targetPath.toPath())
    ) {
        return null
    }
    return cached
}

internal suspend fun activeTaskKeys(session: NSURLSession): Set<TaskMatchKey> =
    suspendCancellableCoroutine { continuation ->
        session.getTasksWithCompletionHandler { _, _, downloadTasks ->
            val keys = downloadTasks.orEmpty()
                .filterIsInstance<NSURLSessionDownloadTask>()
                .filter {
                    it.state == NSURLSessionTaskStateRunning || it.state == NSURLSessionTaskStateSuspended
                }
                .mapNotNull { decodeTaskMetadata(it.taskDescription)?.key }
                .toSet()
            if (continuation.isActive) continuation.resume(keys)
        }
    }

private suspend fun findMatchingTask(
    session: NSURLSession,
    key: TaskMatchKey,
): NSURLSessionDownloadTask? = suspendCancellableCoroutine { continuation ->
    session.getTasksWithCompletionHandler { _, _, downloadTasks ->
        val match = downloadTasks.orEmpty()
            .filterIsInstance<NSURLSessionDownloadTask>()
            .firstOrNull { task ->
                val state = task.state
                val active = state == NSURLSessionTaskStateRunning || state == NSURLSessionTaskStateSuspended
                active && decodeTaskMetadata(task.taskDescription)?.key == key
            }
        if (continuation.isActive) continuation.resume(match)
    }
}

@Suppress("LongParameterList")
private fun buildTaskErrorResult(
    task: NSURLSessionTask,
    error: NSError,
    meta: BackgroundTaskMetadata?,
    fileSystem: FileSystem,
    folders: DownloadFolders?,
    profileCancelled: Boolean,
): DownloadAttemptResult {
    val resumeData = error.userInfo[NSURLSessionDownloadTaskResumeData] as? NSData
    val canResume = meta != null && meta.resumable && !profileCancelled
    if (canResume && resumeData != null) {
        saveResumeData(fileSystem, folders, meta, resumeData)
    }
    val received = meta?.partPath?.let { fileSystem.fileSize(it.toPath()) } ?: 0L
    val isCancelled = task.state == NSURLSessionTaskStateCanceling ||
        (error.domain == NSURLErrorDomain && error.code == NSURLErrorCancelled)
    val apiError = if (isCancelled) ApiError.Unexpected else ApiError.ServerUnreachable
    return DownloadAttemptResult(FetchResult.Cut(received, apiError), statusCode = 0)
}
