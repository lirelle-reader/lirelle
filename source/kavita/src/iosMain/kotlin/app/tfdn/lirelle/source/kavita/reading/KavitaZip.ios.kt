package app.tfdn.lirelle.source.kavita.reading

import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.core.session.PlatformFileSystem
import app.tfdn.lirelle.source.kavita.network.copyBlocks
import app.tfdn.lirelle.source.kavita.network.onDevice
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import kotlin.uuid.Uuid
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.BufferedSink
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import okio.use

private const val ZipCopyBlockBytes = 8192L

internal actual suspend fun copyZipFirstEpub(
    response: HttpResponse,
    total: Long?,
    sink: BufferedSink,
    onProgress: (DownloadProgress) -> Unit,
) {
    val fileSystem = PlatformFileSystem
    val tempZip = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "kavita-zip-${Uuid.random()}.zip"
    var read = 0L
    try {
        onDevice {
            fileSystem.sink(tempZip).buffer().use { tempSink ->
                copyBlocks(response.bodyAsChannel(), tempSink) { bytes ->
                    read += bytes
                    onProgress(DownloadProgress(read, total))
                }
                tempSink.flush()
            }
        }
        extractFirstEpub(fileSystem, tempZip, sink)
    } finally {
        runCatching { fileSystem.delete(tempZip, mustExist = false) }
    }
}

/**
 * Extracts the first non-directory `.epub` entry from the zip archive at [zipPath] on [fileSystem] into [sink],
 * throwing [ApiErrorException] with [ApiError.Unexpected] when no EPUB entry exists or the archive is invalid.
 */
internal suspend fun extractFirstEpub(
    fileSystem: FileSystem,
    zipPath: Path,
    sink: BufferedSink,
) {
    try {
        val zip = fileSystem.openZip(zipPath)
        val entry = firstEpubEntry(zip) ?: throw ApiErrorException(ApiError.Unexpected)
        copyZipEntry(zip, entry, sink)
    } catch (_: IOException) {
        throw ApiErrorException(ApiError.Unexpected)
    }
}

private fun firstEpubEntry(zip: FileSystem): Path? =
    zip.listRecursively("/".toPath()).firstOrNull { path ->
        zip.metadataOrNull(path)?.isRegularFile == true && path.name.endsWith(".epub", ignoreCase = true)
    }

private suspend fun copyZipEntry(zip: FileSystem, entry: Path, sink: BufferedSink) {
    zip.source(entry).buffer().use { source ->
        val buffer = sink.buffer
        while (true) {
            currentCoroutineContext().ensureActive()
            val bytes = source.read(buffer, ZipCopyBlockBytes)
            if (bytes < 0L) break
            sink.emitCompleteSegments()
        }
    }
    sink.flush()
}
