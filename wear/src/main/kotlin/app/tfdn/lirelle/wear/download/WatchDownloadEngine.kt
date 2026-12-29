package app.tfdn.lirelle.wear.download

import app.tfdn.lirelle.core.watch.WatchBookManifest
import app.tfdn.lirelle.core.watch.WatchDownloadSourceSpec
import app.tfdn.lirelle.core.watch.WatchStoredBook
import app.tfdn.lirelle.core.watch.WatchWireMessage
import app.tfdn.lirelle.wear.storage.WatchLibraryStore
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/** Fetches one file chunk from the paired phone over Bluetooth RFCOMM when Wi-Fi relay is unavailable. */
fun interface RfcommChunkFetcher {
    suspend fun fetchChunk(
        transferId: String,
        fileIndex: Int,
        isCover: Boolean,
        offsetBytes: Long,
    ): WatchWireMessage.RelayFileChunk?
}

/** Result of downloading a book onto the Wear OS watch. */
sealed interface WatchDownloadOutcome {
    data class Completed(val book: WatchStoredBook) : WatchDownloadOutcome
    data class Failed(val message: String, val ticketExpired: Boolean = false) : WatchDownloadOutcome
    data object Cancelled : WatchDownloadOutcome
}

/**
 * Downloads a [WatchBookManifest] into [WatchLibraryStore] using either:
 * 1. Direct HTTPS with BookOrbit `watch-downloads` bearer ticket + HTTP `Range` / `If-Range` resume, or
 * 2. Phone local Wi-Fi HTTP relay with `Range` resume, automatically falling back to Bluetooth RFCOMM
 *    chunks when the phone's Wi-Fi relay is unreachable.
 */
@OptIn(ExperimentalEncodingApi::class)
class WatchDownloadEngine(
    private val httpClient: OkHttpClient,
    private val store: WatchLibraryStore,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val rfcommFetcher: RfcommChunkFetcher? = null,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend fun download(
        transferId: String,
        manifest: WatchBookManifest,
        onProgress: suspend (bytesReceived: Long, totalBytes: Long) -> Unit,
    ): WatchDownloadOutcome = withContext(Dispatchers.IO) {
        val stagingDir = store.stagingDirectory(transferId)
        fileSystem.createDirectories(stagingDir)
        val totalBytes = manifest.tracks.sumOf { it.sizeBytes }
        try {
            var completedTrackBytes = 0L
            manifest.coverFilename?.let { coverName ->
                downloadCoverIfPresent(transferId, manifest, stagingDir / coverName)
            }
            for ((index, track) in manifest.tracks.withIndex()) {
                val targetPath = stagingDir / track.filename
                downloadTrack(
                    transferId = transferId,
                    manifest = manifest,
                    trackIndex = index,
                    targetPath = targetPath,
                ) { fileBytes ->
                    onProgress(completedTrackBytes + fileBytes, totalBytes)
                }
                completedTrackBytes += fileSystem.metadata(targetPath).size ?: track.sizeBytes
            }
            val book = store.commitCompletedBook(
                stagingDir = stagingDir,
                manifest = manifest,
                totalBytes = completedTrackBytes,
                nowEpochMs = nowEpochMs(),
            )
            WatchDownloadOutcome.Completed(book)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (expired: TicketExpiredException) {
            WatchDownloadOutcome.Failed(expired.message ?: "Ticket expired", ticketExpired = true)
        } catch (error: IOException) {
            WatchDownloadOutcome.Failed(error.message ?: "Download failed")
        }
    }

    private suspend fun downloadCoverIfPresent(
        transferId: String,
        manifest: WatchBookManifest,
        targetPath: Path,
    ) {
        when (val source = manifest.source) {
            is WatchDownloadSourceSpec.DirectTicket -> {
                val coverPath = source.coverPath ?: return
                val url = joinUrl(source.baseUrl, coverPath)
                try {
                    downloadHttpFile(url, source.bearerToken, targetPath) {}
                } catch (_: IOException) {
                    // Cover artwork is optional; do not fail audio download if cover is unavailable.
                }
            }
            is WatchDownloadSourceSpec.PhoneRelay -> {
                try {
                    downloadRelayFile(source, RelayTarget(transferId, -1, isCover = true, targetPath)) {}
                } catch (_: IOException) {
                    // Cover artwork is optional.
                }
            }
            is WatchDownloadSourceSpec.WatchConnectivityFiles -> Unit
        }
    }

    private suspend fun downloadTrack(
        transferId: String,
        manifest: WatchBookManifest,
        trackIndex: Int,
        targetPath: Path,
        onFileProgress: suspend (Long) -> Unit,
    ) {
        when (val source = manifest.source) {
            is WatchDownloadSourceSpec.DirectTicket -> {
                val path = source.trackPaths.getOrNull(trackIndex)
                    ?: throw IOException("Missing download path for track $trackIndex")
                downloadHttpFile(joinUrl(source.baseUrl, path), source.bearerToken, targetPath, onFileProgress)
            }
            is WatchDownloadSourceSpec.PhoneRelay -> {
                downloadRelayFile(
                    source,
                    RelayTarget(transferId, trackIndex, isCover = false, targetPath),
                    onFileProgress,
                )
            }
            is WatchDownloadSourceSpec.WatchConnectivityFiles ->
                throw IOException("WatchConnectivity transfer is only supported on watchOS")
        }
    }

    private data class RelayTarget(
        val transferId: String,
        val fileIndex: Int,
        val isCover: Boolean,
        val targetPath: Path,
    )

    private suspend fun downloadRelayFile(
        relay: WatchDownloadSourceSpec.PhoneRelay,
        target: RelayTarget,
        onFileProgress: suspend (Long) -> Unit,
    ) {
        val httpUrl = if (relay.host != null && relay.port != null) {
            val suffix = if (target.isCover) "cover" else "track/${target.fileIndex}"
            "http://${relay.host}:${relay.port}/watch/${relay.sessionToken}/$suffix"
        } else {
            null
        }
        if (httpUrl != null) {
            try {
                downloadHttpFile(
                    url = httpUrl,
                    bearerToken = null,
                    targetPath = target.targetPath,
                    onFileProgress = onFileProgress,
                )
                return
            } catch (error: IOException) {
                if (!relay.fallbackRfcomm || rfcommFetcher == null) throw error
            }
        }
        downloadViaRfcomm(target.transferId, target.fileIndex, target.isCover, target.targetPath, onFileProgress)
    }

    private suspend fun downloadHttpFile(
        url: String,
        bearerToken: String?,
        targetPath: Path,
        onFileProgress: suspend (Long) -> Unit,
    ) {
        val partPath = siblingPath(targetPath, ".part")
        val etagPath = siblingPath(targetPath, ".etag")
        val existingBytes = if (fileSystem.exists(partPath)) fileSystem.metadata(partPath).size ?: 0L else 0L
        val savedEtag = readOptionalText(etagPath)
        val request = buildDownloadRequest(url, bearerToken, existingBytes, savedEtag)
        httpClient.newCall(request).execute().use { response ->
            val code = response.code
            if (code == HttpUnauthorized) throw TicketExpiredException("Watch download ticket expired")
            if (code == HttpRangeNotSatisfiable && existingBytes > 0L) {
                finalizePart(partPath, etagPath, targetPath)
                onFileProgress(existingBytes)
                return
            }
            if (code != HttpOk && code != HttpPartialContent) {
                throw IOException("HTTP $code downloading watch asset")
            }
            response.header("ETag")?.takeIf { it.isNotBlank() }?.let { etag ->
                fileSystem.write(etagPath) { writeUtf8(etag) }
            }
            val append = code == HttpPartialContent && existingBytes > 0L
            writeBodyToPart(response.body.source(), partPath, if (append) existingBytes else 0L, append, onFileProgress)
            finalizePart(partPath, etagPath, targetPath)
        }
    }

    private suspend fun writeBodyToPart(
        source: okio.BufferedSource,
        partPath: Path,
        initialBytes: Long,
        append: Boolean,
        onFileProgress: suspend (Long) -> Unit,
    ) {
        var written = initialBytes
        val sink = if (append) fileSystem.appendingSink(partPath) else fileSystem.sink(partPath)
        sink.use { out ->
            val buffer = okio.Buffer()
            var read = source.read(buffer, CopyChunkBytes)
            while (read >= 0L) {
                out.write(buffer, read)
                written += read
                onFileProgress(written)
                read = source.read(buffer, CopyChunkBytes)
            }
        }
    }

    private fun readOptionalText(path: Path): String? =
        if (fileSystem.exists(path)) fileSystem.read(path) { readUtf8() }.trim().ifEmpty { null } else null

    private suspend fun downloadViaRfcomm(
        transferId: String,
        fileIndex: Int,
        isCover: Boolean,
        targetPath: Path,
        onFileProgress: suspend (Long) -> Unit,
    ) {
        val fetcher = rfcommFetcher ?: throw IOException("RFCOMM fallback unavailable")
        val partPath = siblingPath(targetPath, ".part")
        var offset = if (fileSystem.exists(partPath)) fileSystem.metadata(partPath).size ?: 0L else 0L
        val sink = if (offset > 0L) fileSystem.appendingSink(partPath) else fileSystem.sink(partPath)
        sink.use { out ->
            val buffer = okio.Buffer()
            while (true) {
                val chunk = fetcher.fetchChunk(transferId, fileIndex, isCover, offset)
                    ?: throw IOException("RFCOMM chunk transfer interrupted")
                val decoded = Base64.decode(chunk.dataBase64)
                if (decoded.isNotEmpty()) {
                    buffer.write(decoded)
                    out.write(buffer, decoded.size.toLong())
                    offset += decoded.size
                    onFileProgress(offset)
                }
                if (chunk.eof) break
            }
        }
        finalizePart(partPath, etagPath = null, targetPath = targetPath)
    }

    private fun finalizePart(partPath: Path, etagPath: Path?, targetPath: Path) {
        if (fileSystem.exists(targetPath)) fileSystem.delete(targetPath)
        fileSystem.atomicMove(partPath, targetPath)
        if (etagPath != null && fileSystem.exists(etagPath)) {
            fileSystem.delete(etagPath)
        }
    }

    private class TicketExpiredException(message: String) : IOException(message)

    companion object {
        private const val CopyChunkBytes = 32L * 1024L
        private const val HttpOk = 200
        private const val HttpPartialContent = 206
        private const val HttpUnauthorized = 401
        private const val HttpRangeNotSatisfiable = 416

        private fun joinUrl(baseUrl: String, path: String): String =
            if (path.startsWith("http://") || path.startsWith("https://")) {
                path
            } else {
                baseUrl.trimEnd('/') + "/" + path.trimStart('/')
            }
    }
}

private fun siblingPath(targetPath: Path, suffix: String): Path =
    targetPath.parent?.let { it / "${targetPath.name}$suffix" } ?: "${targetPath.name}$suffix".toPath()

private fun buildDownloadRequest(
    url: String,
    bearerToken: String?,
    existingBytes: Long,
    savedEtag: String?,
): Request = Request.Builder().url(url).get().apply {
    if (bearerToken != null) header("Authorization", "Bearer $bearerToken")
    if (existingBytes > 0L) {
        header("Range", "bytes=$existingBytes-")
        if (savedEtag != null) header("If-Range", savedEtag)
    }
}.build()
