@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.DownloadLocations
import app.tfdn.lirelle.core.downloads.model.DownloadFailure
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.store.FilePlaces
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import app.tfdn.lirelle.core.downloads.store.fileSize
import app.tfdn.lirelle.core.downloads.store.isRegularFile
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.network.UserAgent
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.parseUrl
import kotlin.time.TimeSource
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.IOException
import platform.Foundation.NSData
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.create
import platform.Foundation.setValue
import platform.posix.memcpy

private const val ProgressEveryMillis = 250L
private const val MaxPreEnqueueFiles = 500
private const val BackgroundMaxConnectionsPerHost = 2L
private const val HttpUnauthorized = 401
private const val HttpForbidden = 403
private const val HttpNotFound = 404
private const val HttpTooManyRequests = 429
private const val UserAgentHeader = "User-Agent"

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
        HTTPMaximumConnectionsPerHost = BackgroundMaxConnectionsPerHost
        URLCache = null
        requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
    }

/**
 * `NSURLSessionDownloadTask`-backed [FileFetcher] for iOS, delegating transfers to a shared
 * [IosBackgroundDownloadSession] so downloads continue while the app is suspended or relaunched.
 */
@Suppress("LongParameterList")
class IosUrlSessionDownloader(
    private val files: FilePlaces,
    private val locations: DownloadLocations,
    private val backgroundSession: IosBackgroundDownloadSession,
    private val profileId: String = "",
    private val refusals: IosDownloadRefusals = DefaultIosDownloadRefusals,
    private val authorizer: IosRequestAuthorizer? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val freeBytes: () -> Long = files::freeBytes,
    private val nowMillis: () -> Long = defaultMonotonicMillis(),
    private val userAgent: UserAgent? = null,
    private val sessionAuthorizer: IosSessionAuthorizer? = null,
    private val allowExpensiveNetwork: suspend (BookId, DownloadFormat) -> Boolean = { _, _ -> true },
) : FileFetcher {

    override suspend fun prepareBatch(
        bookId: BookId,
        format: DownloadFormat,
        files: List<PlannedFile>,
    ) = withContext(io) {
        val allowExpensive = allowExpensiveNetwork(bookId, format)
        val serverOrigin = sessionAuthorizer?.serverUrl?.let(::parseUrl)
        val cachedAuth = sessionAuthorizer?.authHeader()
        val batchKey = batchKeyFor(profileId, bookId, format)
        val specs = files.take(MaxPreEnqueueFiles).mapNotNull { file ->
            buildPreEnqueueSpec(bookId, format, file, allowExpensive, serverOrigin, cachedAuth, batchKey)
        }
        backgroundSession.enqueueDownloadBatch(specs)
    }

    override fun cancelBatch(bookId: BookId, format: DownloadFormat) {
        backgroundSession.cancelTasks(batchKey = batchKeyFor(profileId, bookId, format))
    }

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
        if (files.fileSystem.isRegularFile(place.target)) {
            backgroundSession.clearCompletedKey(TaskMatchKey(profileId, place.target.toString(), file.version))
            onProgress(files.fileSystem.fileSize(place.target))
            return@withContext FetchResult.Done
        }
        try {
            val savedResume = readSavedResumeData(place, file.version, file.resumable, files.fileSystem)
            val from = if (savedResume != null) 0L else place.resumableBytes(file)
            val whole = savedResume == null && from > 0 && from == file.expectedBytes
            val url = locations.url(bookId, file.source)
            when {
                whole -> finishWholePart(place, file, from)
                url == null -> FetchResult.Cut(files.fileSystem.fileSize(place.part), ApiError.SessionExpired)
                else -> executeRequest(
                    place = place,
                    url = url,
                    file = file,
                    from = from,
                    resumeData = savedResume,
                    allowExpensive = allowExpensiveNetwork(bookId, format),
                    batchKey = batchKeyFor(profileId, bookId, format),
                    onProgress = onProgress,
                )
            }
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            failed(failure, place, file)
        }
    }

    @Suppress("LongParameterList", "ReturnCount")
    private fun buildPreEnqueueSpec(
        bookId: BookId,
        format: DownloadFormat,
        file: PlannedFile,
        allowExpensive: Boolean,
        serverOrigin: Url?,
        cachedAuth: Pair<String, String>?,
        batchKey: String,
    ): DownloadTransferSpec? {
        val place = PartFile(
            files.file(bookId, format, file.name),
            files.part(bookId, format, file.name),
            files.fileSystem,
        )
        if (files.fileSystem.isRegularFile(place.target)) return null
        val rawUrl = locations.url(bookId, file.source) ?: return null
        val savedResume = readSavedResumeData(place, file.version, file.resumable, files.fileSystem)
        val from = if (savedResume != null) 0L else place.resumableBytes(file)
        if (savedResume == null && from > 0L && from == file.expectedBytes) return null
        val parsedUrl = parseUrl(rawUrl)
        val sameOrigin = parsedUrl != null && serverOrigin != null && isSameOrigin(parsedUrl, serverOrigin)
        val finalUrl = rewriteUrlIfSameOrigin(rawUrl, parsedUrl, sameOrigin)
        val nsUrl = NSURL.URLWithString(finalUrl) ?: return null
        val auth = if (sameOrigin) cachedAuth else null
        val attempt = AttemptRequest(finalUrl, from, auth, savedResume, allowExpensive, batchKey)
        val request = buildDownloadRequest(nsUrl, attempt, userAgent, authorizer)
        val metadata = BackgroundTaskMetadata(
            profileId = profileId,
            targetPath = place.target.toString(),
            partPath = place.part.toString(),
            version = file.version,
            expectedBytes = file.expectedBytes,
            fileKind = file.kind.name,
            fromBytes = from,
            resumable = file.resumable,
            usedResumeData = savedResume != null,
            batchKey = batchKey,
        )
        return DownloadTransferSpec(
            request = request,
            metadata = metadata,
            resumeData = savedResume,
            fileSystem = files.fileSystem,
            folders = files.folders,
            refusals = refusals,
            freeBytes = freeBytes,
            nowMillis = nowMillis,
            onProgress = {},
        )
    }

    @Suppress("LongParameterList")
    private suspend fun executeRequest(
        place: PartFile,
        url: String,
        file: PlannedFile,
        from: Long,
        resumeData: NSData?,
        allowExpensive: Boolean,
        batchKey: String,
        onProgress: (Long) -> Unit,
    ): FetchResult {
        val parsedUrl = parseUrl(url)
        val serverOrigin = sessionAuthorizer?.serverUrl?.let(::parseUrl)
        val sameOrigin = parsedUrl != null && serverOrigin != null && isSameOrigin(parsedUrl, serverOrigin)

        val initialAuth = if (sameOrigin) sessionAuthorizer?.authHeader() else null
        val initialUrl = rewriteUrlIfSameOrigin(url, parsedUrl, sameOrigin)
        val first = runAttempt(
            place = place,
            file = file,
            attempt = AttemptRequest(initialUrl, from, initialAuth, resumeData, allowExpensive, batchKey),
            onProgress = onProgress,
        )
        if (sameOrigin && sessionAuthorizer != null && first.statusCode == HttpUnauthorized) {
            // Resume data carries the stale Authorization header; drop it before retrying with refreshed auth.
            files.fileSystem.deleteQuietly(place.resume)
            if (sessionAuthorizer.onUnauthorized(initialAuth?.second)) {
                val refreshedAuth = sessionAuthorizer.authHeader()
                if (refreshedAuth != null) {
                    val refreshedUrl = rewriteUrlIfSameOrigin(url, parsedUrl, sameOrigin = true)
                    val retryFrom = place.resumableBytes(file)
                    val retry = AttemptRequest(
                        url = refreshedUrl,
                        from = retryFrom,
                        authHeader = refreshedAuth,
                        resumeData = null,
                        allowExpensive = allowExpensive,
                        batchKey = batchKey,
                    )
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
    ): DownloadAttemptResult {
        val nsUrl = NSURL.URLWithString(attempt.url)
            ?: return DownloadAttemptResult(
                result = FetchResult.Cut(files.fileSystem.fileSize(place.part), ApiError.Unexpected),
                statusCode = 0,
            )
        val request = buildDownloadRequest(nsUrl, attempt, userAgent, authorizer)
        val metadata = BackgroundTaskMetadata(
            profileId = profileId,
            targetPath = place.target.toString(),
            partPath = place.part.toString(),
            version = file.version,
            expectedBytes = file.expectedBytes,
            fileKind = file.kind.name,
            fromBytes = attempt.from,
            resumable = file.resumable,
            usedResumeData = attempt.resumeData != null,
            batchKey = attempt.batchKey,
        )
        val spec = DownloadTransferSpec(
            request = request,
            metadata = metadata,
            resumeData = attempt.resumeData,
            fileSystem = files.fileSystem,
            folders = files.folders,
            refusals = refusals,
            freeBytes = freeBytes,
            nowMillis = nowMillis,
            onProgress = onProgress,
        )
        return backgroundSession.download(spec)
    }

    private fun finishWholePart(place: PartFile, file: PlannedFile, totalBytes: Long): FetchResult {
        val length = files.fileSystem.fileSize(place.part)
        if (totalBytes != length) {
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

    private fun failed(failure: IOException, place: PartFile, file: PlannedFile): FetchResult {
        val received = files.fileSystem.fileSize(place.part)
        return when {
            failure.saysNoSpace() -> FetchResult.Refused(noSpace(file.expectedBytes?.minus(received)))
            else -> FetchResult.Cut(received, ApiError.ServerUnreachable)
        }
    }

    private fun noSpace(leftBytes: Long?): DownloadFailure.NoSpace {
        val missing = (leftBytes ?: 0).coerceAtLeast(0) + FreeFloorBytes - freeBytes()
        return DownloadFailure.NoSpace(missing.coerceAtLeast(1))
    }
}

private data class AttemptRequest(
    val url: String,
    val from: Long,
    val authHeader: Pair<String, String>?,
    val resumeData: NSData?,
    val allowExpensive: Boolean,
    val batchKey: String,
)

private fun buildDownloadRequest(
    nsUrl: NSURL,
    attempt: AttemptRequest,
    userAgent: UserAgent?,
    authorizer: IosRequestAuthorizer?,
): NSMutableURLRequest = NSMutableURLRequest.requestWithURL(nsUrl).apply {
    setAllowsExpensiveNetworkAccess(attempt.allowExpensive)
    if (attempt.from > 0L) setValue("bytes=${attempt.from}-", forHTTPHeaderField = "Range")
    userAgent?.let { setValue(it.value, forHTTPHeaderField = UserAgentHeader) }
    attempt.authHeader?.let { (name, value) -> setValue(value, forHTTPHeaderField = name) }
    authorizer?.authorize(this)
}

private fun batchKeyFor(profileId: String, bookId: BookId, format: DownloadFormat): String =
    "$profileId:${bookId.value}:${format.name}"

private fun isSameOrigin(request: Url, server: Url): Boolean =
    request.protocol.name.equals(server.protocol.name, ignoreCase = true) &&
        request.host.equals(server.host, ignoreCase = true) &&
        request.port == server.port

internal class ProgressTracker(private val now: () -> Long, private val tell: (Long) -> Unit) {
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

internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    val out = ByteArray(size)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return out
}

internal fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}
