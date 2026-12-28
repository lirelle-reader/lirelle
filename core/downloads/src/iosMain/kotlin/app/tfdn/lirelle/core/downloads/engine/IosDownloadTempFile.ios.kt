@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.model.DownloadFailure
import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import app.tfdn.lirelle.core.downloads.store.fileSize
import app.tfdn.lirelle.core.downloads.store.isRegularFile
import app.tfdn.lirelle.core.network.ApiError
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLSessionDownloadTask

internal const val FreeFloorBytes = 16L * 1024 * 1024
internal const val PartialContent = 206
internal const val RangeNotSatisfiable = 416
internal const val HttpSuccessStart = 200
internal const val HttpSuccessEnd = 299
internal const val MaxRefusalBodyBytes = 4096

private val ContentRangeRegex = Regex("""bytes (\d+)-\d+/(\d+|\*)""")
private val UnsatisfiableRangeRegex = Regex("""bytes \*/\d+""")
private val NoSpaceMessages = listOf("ENOSPC", "No space left on device")

internal data class IosBodyStart(val from: Long, val totalBytes: Long?)

@Suppress("LongParameterList")
internal fun processDownloadedTempFile(
    task: NSURLSessionDownloadTask,
    location: NSURL,
    meta: BackgroundTaskMetadata,
    fileSystem: FileSystem,
    folders: DownloadFolders?,
    refusals: IosDownloadRefusals,
    freeBytes: () -> Long,
): DownloadAttemptResult {
    val place = PartFile(meta.targetPath.toPath(), meta.partPath.toPath(), fileSystem)
    val http = task.response as? NSHTTPURLResponse
        ?: return DownloadAttemptResult(FetchResult.Cut(fileSystem.fileSize(place.part), ApiError.Unexpected), 0)

    val code = http.statusCode.toInt()
    val contentRange = http.valueForHTTPHeaderField("Content-Range")
    if (code !in HttpSuccessStart..HttpSuccessEnd) {
        return handleNonSuccessResponse(code, contentRange, meta, place, location, fileSystem, refusals)
    }

    val contentLength = task.response?.expectedContentLength?.takeIf { it >= 0L }
    val start = if (meta.usedResumeData) {
        IosBodyStart(0L, meta.expectedBytes)
    } else {
        parseBodyStart(code, contentRange, contentLength, meta.fromBytes)
    }
    val tempPath = location.path?.toPath()
    return when {
        start == null -> {
            place.discard()
            DownloadAttemptResult(FetchResult.Cut(0L, ApiError.Unexpected), code)
        }
        tempPath == null -> DownloadAttemptResult(
            FetchResult.Cut(fileSystem.fileSize(place.part), ApiError.Unexpected),
            code,
        )
        else -> commitDownloadedTempFile(tempPath, place, meta, start, fileSystem, folders, freeBytes, code)
    }
}

@Suppress("LongParameterList")
private fun commitDownloadedTempFile(
    tempPath: Path,
    place: PartFile,
    meta: BackgroundTaskMetadata,
    start: IosBodyStart,
    fileSystem: FileSystem,
    folders: DownloadFolders?,
    freeBytes: () -> Long,
    statusCode: Int,
): DownloadAttemptResult {
    val available = freeBytes()
    if (available < FreeFloorBytes) {
        val extra = if (start.from > 0L) FileSystem.SYSTEM.fileSize(tempPath) else 0L
        val missing = extra + FreeFloorBytes - available
        return DownloadAttemptResult(
            FetchResult.Refused(DownloadFailure.NoSpace(missing.coerceAtLeast(1L))),
            statusCode,
        )
    }
    return try {
        val parent = place.target.parent
        if (folders != null) {
            if (!folders.make(parent)) throw IOException("No folder for download target")
        } else if (parent != null && fileSystem.metadataOrNull(parent)?.isDirectory != true) {
            fileSystem.createDirectories(parent)
        }
        val moved = start.from == 0L && moveZeroOffsetTemp(tempPath, place, meta.version, fileSystem, folders)
        if (!moved) {
            val noSpace = copyTempIntoPart(tempPath, place, start.from > 0L, fileSystem, freeBytes)
            if (noSpace != null) return DownloadAttemptResult(noSpace, statusCode)
        }
        val expectedTotal = start.totalBytes ?: meta.expectedBytes
        DownloadAttemptResult(finishPartFile(place, meta.kind, expectedTotal, fileSystem), statusCode)
    } catch (failure: IOException) {
        val received = fileSystem.fileSize(place.part)
        val result = if (failure.saysNoSpace()) {
            val left = meta.expectedBytes?.minus(received)
            val missing = (left ?: 0L).coerceAtLeast(0L) + FreeFloorBytes - freeBytes()
            FetchResult.Refused(DownloadFailure.NoSpace(missing.coerceAtLeast(1L)))
        } else {
            FetchResult.Cut(received, ApiError.Unexpected)
        }
        DownloadAttemptResult(result, statusCode)
    }
}

private fun moveZeroOffsetTemp(
    tempPath: Path,
    place: PartFile,
    version: String?,
    fileSystem: FileSystem,
    folders: DownloadFolders?,
): Boolean {
    if (folders != null) {
        place.begin(version, folders)
    } else {
        val versionPath = (place.part.toString() + ".version").toPath()
        fileSystem.write(versionPath) { writeUtf8(version.orEmpty()) }
        fileSystem.write(place.part) { }
    }
    return fileSystem == FileSystem.SYSTEM && runCatching {
        FileSystem.SYSTEM.atomicMove(tempPath, place.part)
        true
    }.getOrDefault(false)
}

private fun copyTempIntoPart(
    tempPath: Path,
    place: PartFile,
    append: Boolean,
    fileSystem: FileSystem,
    freeBytes: () -> Long,
): FetchResult? {
    val tempSize = FileSystem.SYSTEM.fileSize(tempPath)
    val available = freeBytes()
    if (available < tempSize + FreeFloorBytes) {
        val missing = tempSize + FreeFloorBytes - available
        return FetchResult.Refused(DownloadFailure.NoSpace(missing.coerceAtLeast(1L)))
    }
    FileSystem.SYSTEM.source(tempPath).buffer().use { source ->
        val sink = if (append) fileSystem.appendingSink(place.part) else fileSystem.sink(place.part)
        sink.buffer().use { buffered ->
            buffered.writeAll(source)
            buffered.flush()
        }
    }
    return null
}

@Suppress("LongParameterList")
private fun handleNonSuccessResponse(
    code: Int,
    contentRange: String?,
    meta: BackgroundTaskMetadata,
    place: PartFile,
    location: NSURL,
    fileSystem: FileSystem,
    refusals: IosDownloadRefusals,
): DownloadAttemptResult {
    if (meta.fromBytes > 0L &&
        (code == RangeNotSatisfiable || contentRange?.trim()?.matches(UnsatisfiableRangeRegex) == true)
    ) {
        place.discard()
        return DownloadAttemptResult(FetchResult.Cut(0L, ApiError.Unexpected), statusCode = code)
    }
    if (meta.usedResumeData) {
        fileSystem.deleteQuietly(place.resume)
    }
    val body = location.path?.toPath()?.let { tempPath ->
        runCatching {
            FileSystem.SYSTEM.source(tempPath).buffer().use { source ->
                val buffer = ByteArray(MaxRefusalBodyBytes)
                val read = source.read(buffer, 0, buffer.size)
                if (read <= 0) null else buffer.decodeToString(0, read).ifEmpty { null }
            }
        }.getOrNull()
    }
    return DownloadAttemptResult(
        result = FetchResult.Refused(refusals.failure(code, body)),
        statusCode = code,
    )
}

private fun finishPartFile(
    place: PartFile,
    kind: FileKind?,
    totalBytes: Long?,
    fileSystem: FileSystem,
): FetchResult {
    val length = fileSystem.fileSize(place.part)
    if (totalBytes != null && totalBytes != length) {
        if (length > totalBytes) place.discard()
        return FetchResult.Cut(fileSystem.fileSize(place.part), ApiError.Unexpected)
    }
    if (kind != null && !kind.isKindOf(place.part, fileSystem)) {
        place.discard()
        return FetchResult.Refused(DownloadFailure.NotAnEpub)
    }
    place.complete()
    return FetchResult.Done
}

internal fun saveResumeData(
    fileSystem: FileSystem,
    folders: DownloadFolders?,
    meta: BackgroundTaskMetadata,
    resumeData: NSData,
) {
    val bytes = resumeData.toByteArray()
    if (bytes.isEmpty()) return
    val place = PartFile(meta.targetPath.toPath(), meta.partPath.toPath(), fileSystem)
    runCatching {
        val parent = place.target.parent
        if (folders != null) {
            if (!folders.make(parent)) return@runCatching
        } else if (parent != null && fileSystem.metadataOrNull(parent)?.isDirectory != true) {
            fileSystem.createDirectories(parent)
        }
        val versionPath = (place.part.toString() + ".version").toPath()
        fileSystem.write(versionPath) { writeUtf8(meta.version.orEmpty()) }
        fileSystem.write(place.resume) { write(bytes) }
    }
}

internal fun readSavedResumeData(
    place: PartFile,
    version: String?,
    resumable: Boolean,
    fileSystem: FileSystem,
): NSData? {
    if (!resumable || !fileSystem.isRegularFile(place.resume)) return null
    val versionPath = (place.part.toString() + ".version").toPath()
    val savedVersion = if (fileSystem.isRegularFile(versionPath)) {
        runCatching { fileSystem.read(versionPath) { readUtf8() } }.getOrNull()
    } else {
        null
    }
    if (savedVersion != version.orEmpty()) {
        fileSystem.deleteQuietly(place.resume)
        return null
    }
    val bytes = runCatching { fileSystem.read(place.resume) { readByteArray() } }.getOrNull()
    if (bytes == null || bytes.isEmpty()) return null
    return bytes.toNSData()
}

internal fun parseBodyStart(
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

internal fun IOException.saysNoSpace(): Boolean = generateSequence<Throwable>(this) { it.cause }
    .any { failure -> NoSpaceMessages.any { failure.message?.contains(it) == true } }
