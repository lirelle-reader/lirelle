@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.model.DownloadFailure
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.store.FilePlaces
import app.tfdn.lirelle.core.downloads.store.fileSize
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.platform.PlatformLock
import app.tfdn.lirelle.core.ids.platform.withLock
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.parseUrl
import kotlin.coroutines.resume
import kotlin.time.TimeSource
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseCancel
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionTaskStateCanceling
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.setValue
import platform.darwin.NSObject
import platform.posix.memcpy
import okio.BufferedSink
import okio.IOException
import okio.buffer

private const val FreeFloorBytes = 16L * 1024 * 1024
private const val FreeCheckIntervalBytes = 2L * 1024 * 1024
private const val PartialContent = 206
private const val RangeNotSatisfiable = 416
private const val ProgressEveryMillis = 250L
private const val HttpSuccessStart = 200
private const val HttpSuccessEnd = 299
private const val HttpUnauthorized = 401
private const val HttpForbidden = 403
private const val HttpNotFound = 404
private const val HttpTooManyRequests = 429
private const val MaxRefusalBodyBytes = 4096
private const val UserAgentHeader = "User-Agent"

private val ContentRangeRegex = Regex("""bytes (\d+)-\d+/(\d+|\*)""")
private val UnsatisfiableRangeRegex = Regex("""bytes \*/\d+""")
private val NoSpaceMessages = listOf("ENOSPC", "No space left on device")

/** Maps an unsuccessful HTTP response to a [DownloadFailure] on iOS. */
fun interface IosDownloadRefusals {
    fun failure(statusCode: Int, bodyText: String?): DownloadFailure
}

/** Optional hook to attach profile authentication headers or cookies to an outgoing download request. */
fun interface IosRequestAuthorizer {
    fun authorize(request: NSMutableURLRequest)
}

/** Default HTTP refusal mapping used when a source-specific mapper is not supplied. */
object DefaultIosDownloadRefusals : IosDownloadRefusals {
    override fun failure(statusCode: Int, bodyText: String?): DownloadFailure = when (statusCode) {
        HttpUnauthorized -> DownloadFailure.Server(ApiError.SessionExpired)
        HttpForbidden -> DownloadFailure.NotAllowed
        HttpNotFound -> DownloadFailure.Server(ApiError.NotFound)
        HttpTooManyRequests -> DownloadFailure.Server(ApiError.TooManyAttempts)
        else -> DownloadFailure.Server(ApiError.Unexpected)
    }
}

/** Creates an iOS background `NSURLSessionConfiguration` suitable for long-running book transfers. */
fun backgroundUrlSessionConfiguration(identifier: String): NSURLSessionConfiguration =
    NSURLSessionConfiguration.backgroundSessionConfigurationWithIdentifier(identifier).apply {
        sessionSendsLaunchEvents = true
        discretionary = false
    }

/** Default ephemeral `NSURLSessionConfiguration` with caching disabled so large files stream straight to disk. */
private fun defaultDownloadSessionConfiguration(): NSURLSessionConfiguration =
    NSURLSessionConfiguration.ephemeralSessionConfiguration().apply {
        URLCache = null
        requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
    }

/**
 * `NSURLSession`-backed [FileFetcher] for iOS. Streams chunks directly into [PartFile] on Okio `FileSystem`
 * with HTTP `Range` resume, disk free-space guard, and coroutine cancellation propagation.
 */
@Suppress("LongParameterList")
class IosUrlSessionDownloader(
    private val files: FilePlaces,
    private val locations: DownloadLocations,
    private val refusals: IosDownloadRefusals = DefaultIosDownloadRefusals,
    private val configuration: NSURLSessionConfiguration = defaultDownloadSessionConfiguration(),
    private val authorizer: IosRequestAuthorizer? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val freeBytes: () -> Long = files::freeBytes,
    private val nowMillis: () -> Long = defaultMonotonicMillis(),
    private val userAgent: UserAgent? = null,
    private val sessionAuthorizer: IosSessionAuthorizer? = null,
) : FileFetcher {

    override suspend fun fetch(
        bookId: BookId,
        format: DownloadFormat,
        file: PlannedFile,
        onProgress: (receivedBytes: Long) -> Unit,
    ): FetchResult = withContext(io) {
        val place = PartFile(
            files.file(bookId, format, file.name),
            files.part(bookId, format, file.name),
            files.fileSystem,
        )
        try {
            val from = place.resumableBytes(file)
            val whole = from > 0 && from == file.expectedBytes
            val url = locations.url(bookId, file.source)
            when {
                whole -> finish(place, file, from)
                url == null -> FetchResult.Cut(files.fileSystem.fileSize(place.part), ApiError.SessionExpired)
                else -> executeRequest(place, url, file, from, onProgress)
            }
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            failed(failure, place, file)
        }
    }

    private suspend fun executeRequest(
        place: PartFile,
        url: String,
        file: PlannedFile,
        from: Long,
        onProgress: (Long) -> Unit,
    ): FetchResult {
        val parsedUrl = parseUrl(url)
        val serverOrigin = sessionAuthorizer?.serverUrl?.let(::parseUrl)
        val sameOrigin = parsedUrl != null && serverOrigin != null && isSameOrigin(parsedUrl, serverOrigin)

        val initialAuth = if (sameOrigin) sessionAuthorizer?.authHeader() else null
        val initialUrl = rewriteUrlIfSameOrigin(url, parsedUrl, sameOrigin)
        val first = runAttempt(place, file, AttemptRequest(initialUrl, from, initialAuth), onProgress)
        if (sameOrigin && sessionAuthorizer != null && first.statusCode == HttpUnauthorized) {
            if (sessionAuthorizer.onUnauthorized(initialAuth?.second)) {
                val refreshedAuth = sessionAuthorizer.authHeader()
                if (refreshedAuth != null) {
                    val refreshedUrl = rewriteUrlIfSameOrigin(url, parsedUrl, sameOrigin = true)
                    val retry = AttemptRequest(refreshedUrl, from, refreshedAuth)
                    return runAttempt(place, file, retry, onProgress).result
                }
            }
        }
        return first.result
    }

    private fun rewriteUrlIfSameOrigin(rawUrl: String, parsedUrl: Url?, sameOrigin: Boolean): String {
        val auth = sessionAuthorizer
        if (!sameOrigin || parsedUrl == null || auth == null) return rawUrl
        val builder = URLBuilder(parsedUrl)
        auth.rewriteSameOriginUrl(builder)
        return builder.buildString()
    }

    private suspend fun runAttempt(
        place: PartFile,
        file: PlannedFile,
        attempt: AttemptRequest,
        onProgress: (Long) -> Unit,
    ): AttemptResult {
        val nsUrl = NSURL.URLWithString(attempt.url)
            ?: return AttemptResult(
                result = FetchResult.Cut(files.fileSystem.fileSize(place.part), ApiError.Unexpected),
                statusCode = 0,
            )
        val request = NSMutableURLRequest.requestWithURL(nsUrl).apply {
            if (attempt.from > 0L) setValue("bytes=${attempt.from}-", forHTTPHeaderField = "Range")
            userAgent?.let { setValue(it.value, forHTTPHeaderField = UserAgentHeader) }
            attempt.authHeader?.let { (name, value) -> setValue(value, forHTTPHeaderField = name) }
            authorizer?.authorize(this)
        }

        return suspendCancellableCoroutine { continuation ->
            val transfer = TransferState(
                place = place,
                file = file,
                from = attempt.from,
                onProgress = onProgress,
                host = this,
            )
            val delegate = TransferDelegate(transfer) { outcome ->
                if (continuation.isActive) continuation.resume(outcome)
            }
            val delegateQueue = NSOperationQueue().apply {
                maxConcurrentOperationCount = 1
            }
            val session = NSURLSession.sessionWithConfiguration(
                configuration = configuration,
                delegate = delegate,
                delegateQueue = delegateQueue,
            )
            val task = session.dataTaskWithRequest(request)
            continuation.invokeOnCancellation {
                task.cancel()
                session.invalidateAndCancel()
            }
            task.resume()
            session.finishTasksAndInvalidate()
        }
    }

    internal fun finish(place: PartFile, file: PlannedFile, totalBytes: Long?): FetchResult {
        val length = files.fileSystem.fileSize(place.part)
        if (totalBytes != null && totalBytes != length) {
            if (length > totalBytes) place.discard()
            return FetchResult.Cut(files.fileSystem.fileSize(place.part), ApiError.Unexpected)
        }
        if (!file.kind.isKindOf(place.part, files.fileSystem)) {
            place.discard()
            return FetchResult.Refused(DownloadFailure.NotAnEpub)
        }
        place.complete()
        return FetchResult.Done
    }

    internal fun failed(failure: IOException, place: PartFile, file: PlannedFile): FetchResult {
        val received = files.fileSystem.fileSize(place.part)
        return when {
            failure.saysNoSpace() -> FetchResult.Refused(noSpace(file.expectedBytes?.minus(received)))
            failure is IosWriteFailed -> FetchResult.Cut(received, ApiError.Unexpected)
            else -> FetchResult.Cut(received, ApiError.ServerUnreachable)
        }
    }

    private fun noSpace(leftBytes: Long?): DownloadFailure.NoSpace {
        val missing = (leftBytes ?: 0).coerceAtLeast(0) + FreeFloorBytes - freeBytes()
        return DownloadFailure.NoSpace(missing.coerceAtLeast(1))
    }
    internal val filesRef: FilePlaces get() = files
    internal val refusalsRef: IosDownloadRefusals get() = refusals
    internal val freeBytesRef: () -> Long get() = freeBytes
    internal val nowMillisRef: () -> Long get() = nowMillis
}

private class TransferState(
    val place: PartFile,
    val file: PlannedFile,
    val from: Long,
    val onProgress: (Long) -> Unit,
    val host: IosUrlSessionDownloader,
) {
    val files: FilePlaces get() = host.filesRef
    val refusals: IosDownloadRefusals get() = host.refusalsRef
    val freeBytes: () -> Long get() = host.freeBytesRef
    val nowMillis: () -> Long get() = host.nowMillisRef
    fun finish(place: PartFile, file: PlannedFile, totalBytes: Long?): FetchResult =
        host.finish(place, file, totalBytes)
    fun failed(failure: IOException, place: PartFile, file: PlannedFile): FetchResult =
        host.failed(failure, place, file)
    val lock = PlatformLock()
    var sink: BufferedSink? = null
    var expectedTotalBytes: Long? = null
    var received: Long = 0L
    var bytesSinceFreeCheck: Long = FreeCheckIntervalBytes
    var progress: ProgressTracker? = null
    var earlyOutcome: FetchResult? = null
    var statusCode: Int = 0
    val refusalBody = okio.Buffer()
    var collectRefusalBody: Boolean = false
}

private data class AttemptRequest(val url: String, val from: Long, val authHeader: Pair<String, String>?)

private data class AttemptResult(val result: FetchResult, val statusCode: Int)

private class TransferDelegate(
    private val state: TransferState,
    private val onComplete: (AttemptResult) -> Unit,
) : NSObject(),
    NSURLSessionDataDelegateProtocol {

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveResponse: NSURLResponse,
        completionHandler: (NSURLSessionResponseDisposition) -> Unit,
    ) {
        val http = didReceiveResponse as? NSHTTPURLResponse
        if (http == null) {
            state.lock.withLock {
                state.earlyOutcome = FetchResult.Cut(
                    state.files.fileSystem.fileSize(state.place.part),
                    ApiError.Unexpected,
                )
            }
            completionHandler(NSURLSessionResponseCancel)
            return
        }

        val code = http.statusCode.toInt()
        val isSuccess = code in HttpSuccessStart..HttpSuccessEnd
        val contentRange = http.valueForHTTPHeaderField("Content-Range")
        val contentLength = didReceiveResponse.expectedContentLength.takeIf { it >= 0L }
        val start = if (isSuccess) parseBodyStart(code, contentRange, contentLength, state.from) else null

        when {
            start != null -> {
                val initError = openSink(start)
                if (initError != null) {
                    state.lock.withLock { state.earlyOutcome = initError }
                    completionHandler(NSURLSessionResponseCancel)
                } else {
                    completionHandler(NSURLSessionResponseAllow)
                }
            }
            isSuccess || (state.from > 0 && isUnsatisfiableRange(code, contentRange)) -> {
                state.place.discard()
                state.lock.withLock {
                    state.earlyOutcome = FetchResult.Cut(0L, ApiError.Unexpected)
                }
                completionHandler(NSURLSessionResponseCancel)
            }
            else -> {
                state.lock.withLock {
                    state.statusCode = code
                    state.collectRefusalBody = true
                }
                completionHandler(NSURLSessionResponseAllow)
            }
        }
    }

    private fun openSink(start: IosBodyStart): FetchResult? = try {
        if (start.from == 0L) state.place.begin(state.file.version, state.files.folders)
        val total = start.totalBytes ?: state.file.expectedBytes
        val tracker = ProgressTracker(state.nowMillis, state.onProgress)
        val sink = state.files.fileSystem.appendingSink(state.place.part).buffer()
        state.lock.withLock {
            state.expectedTotalBytes = total
            state.received = start.from
            state.progress = tracker
            state.sink = sink
        }
        tracker.received(start.from)
        null
    } catch (failure: IOException) {
        state.failed(IosWriteFailed(failure), state.place, state.file)
    }

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveData: NSData,
    ) = autoreleasepool {
        val bytes = didReceiveData.toByteArray()
        if (bytes.isEmpty()) return@autoreleasepool

        var cancelTask = false
        var progressUpdate: Pair<ProgressTracker, Long>? = null
        state.lock.withLock {
            if (state.collectRefusalBody) {
                val remaining = MaxRefusalBodyBytes - state.refusalBody.size.toInt()
                if (remaining > 0) {
                    state.refusalBody.write(bytes, 0, minOf(bytes.size, remaining))
                }
                return@withLock
            }
            val sink = state.sink ?: return@withLock
            state.bytesSinceFreeCheck += bytes.size
            if (state.bytesSinceFreeCheck >= FreeCheckIntervalBytes) {
                state.bytesSinceFreeCheck = 0L
                val available = state.freeBytes()
                if (available < FreeFloorBytes) {
                    val left = state.expectedTotalBytes?.minus(state.received)
                    val missing = (left ?: 0L).coerceAtLeast(0L) + FreeFloorBytes - available
                    state.earlyOutcome = FetchResult.Refused(DownloadFailure.NoSpace(missing.coerceAtLeast(1L)))
                    cancelTask = true
                    return@withLock
                }
            }
            try {
                sink.write(bytes)
                state.received += bytes.size
                state.progress?.let { progressUpdate = it to state.received }
            } catch (failure: IOException) {
                state.earlyOutcome = state.failed(IosWriteFailed(failure), state.place, state.file)
                cancelTask = true
            }
        }
        progressUpdate?.let { (tracker, received) -> tracker.received(received) }
        if (cancelTask) dataTask.cancel()
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didCompleteWithError: NSError?,
    ) = autoreleasepool {
        val result = state.lock.withLock {
            val sink = state.sink
            state.sink = null
            var flushError: FetchResult? = null
            if (sink != null) {
                try {
                    sink.flush()
                } catch (failure: IOException) {
                    flushError = state.failed(IosWriteFailed(failure), state.place, state.file)
                } finally {
                    runCatching { sink.close() }
                }
            }

            when {
                state.earlyOutcome != null -> state.earlyOutcome!!
                flushError != null -> flushError
                state.collectRefusalBody && didCompleteWithError == null -> {
                    val body = state.refusalBody.readUtf8()
                    FetchResult.Refused(state.refusals.failure(state.statusCode, body.ifEmpty { null }))
                }
                didCompleteWithError != null -> {
                    val received = state.files.fileSystem.fileSize(state.place.part)
                    val isCancelled = task.state == NSURLSessionTaskStateCanceling ||
                        (didCompleteWithError.domain == NSURLErrorDomain &&
                            didCompleteWithError.code == NSURLErrorCancelled)
                    val apiError = if (isCancelled) ApiError.Unexpected else ApiError.ServerUnreachable
                    FetchResult.Cut(received, apiError)
                }
                else -> {
                    state.onProgress(state.received)
                    state.finish(state.place, state.file, state.expectedTotalBytes)
                }
            }
        }
        val code = state.lock.withLock { state.statusCode }
        onComplete(AttemptResult(result, code))
    }
}

private fun isSameOrigin(request: Url, server: Url): Boolean =
    request.protocol.name.equals(server.protocol.name, ignoreCase = true) &&
        request.host.equals(server.host, ignoreCase = true) &&
        request.port == server.port

private data class IosBodyStart(val from: Long, val totalBytes: Long?)

private fun parseBodyStart(
    code: Int,
    contentRange: String?,
    contentLength: Long?,
    asked: Long,
): IosBodyStart? {
    if (code != PartialContent) return IosBodyStart(0L, contentLength)
    val range = contentRange?.let { ContentRangeRegex.matchEntire(it.trim()) } ?: return null
    val (from, total) = range.destructured
    return IosBodyStart(asked, total.toLongOrNull()).takeIf { from.toLongOrNull() == asked }
}

private fun isUnsatisfiableRange(code: Int, contentRange: String?): Boolean =
    code == RangeNotSatisfiable || contentRange?.trim()?.matches(UnsatisfiableRangeRegex) == true

private class IosWriteFailed(cause: IOException) : IOException(cause.message, cause)

private fun IOException.saysNoSpace(): Boolean = generateSequence<Throwable>(this) { it.cause }
    .any { failure -> NoSpaceMessages.any { failure.message?.contains(it) == true } }

private class ProgressTracker(private val now: () -> Long, private val tell: (Long) -> Unit) {
    private var toldAt: Long? = null

    fun received(bytes: Long) {
        val time = now()
        val last = toldAt
        if (last != null && time - last < ProgressEveryMillis) return
        toldAt = time
        tell(bytes)
    }
}

private fun defaultMonotonicMillis(): () -> Long {
    val origin = TimeSource.Monotonic.markNow()
    return { origin.elapsedNow().inWholeMilliseconds }
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    val out = ByteArray(size)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return out
}
