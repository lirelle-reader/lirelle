package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import app.tfdn.lirelle.core.downloads.store.isRegularFile
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer

private const val PartSuffix = ".part"

private val KeptJson = Json { ignoreUnknownKeys = true }

private val Path.part: Path get() = (toString() + PartSuffix).toPath()

/**
 * Whole or not at all: written beside the file, then moved onto it. What cannot be written is only not kept,
 * and nothing is once the profile closed: [folders] makes the file's folder, or refuses to.
 */
private fun Path.replaceWith(folders: DownloadFolders, write: (Path) -> Boolean): Boolean {
    val fileSystem = folders.fileSystem
    val part = part
    val written = try {
        if (folders.make(parent) && write(part)) {
            fileSystem.atomicMove(part, this)
            true
        } else {
            false
        }
    } catch (_: IOException) {
        false
    }
    if (!written) fileSystem.deleteQuietly(part)
    return written
}

internal fun <T> Path.writeJson(folders: DownloadFolders, serializer: KSerializer<T>, value: T): Boolean =
    replaceWith(folders) { part ->
        folders.fileSystem.write(part) { writeUtf8(KeptJson.encodeToString(serializer, value)) }
        true
    }

/** Null when there is none, or when it no longer reads. */
internal fun <T> Path.readJson(serializer: KSerializer<T>, fileSystem: FileSystem = FileSystem.SYSTEM): T? = try {
    if (fileSystem.isRegularFile(this)) {
        KeptJson.decodeFromString(serializer, fileSystem.read(this) { readUtf8() })
    } else {
        null
    }
} catch (_: IOException) {
    null
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** Fetches [url] into [target]; when it cannot be, [target] stays as it was. */
internal fun OkHttpClient.fetchInto(url: String, target: Path, folders: DownloadFolders): Boolean =
    target.replaceWith(folders) { part ->
        val request = try {
            Request.Builder().url(url).build()
        } catch (_: IllegalArgumentException) {
            return@replaceWith false
        }
        newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                folders.fileSystem.sink(part).buffer().use { sink ->
                    sink.writeAll(response.body.source())
                }
            }
            response.isSuccessful
        }
    }

/** Keeps the image at [url] in [target], as [fetchInto]; a book that has no such image ([url] is null) keeps none. */
internal fun OkHttpClient.keepImage(url: String?, target: Path, folders: DownloadFolders) {
    if (url == null) folders.fileSystem.deleteQuietly(target) else fetchInto(url, target, folders)
}

/** With what an interrupted write left beside it. */
internal fun Path.deleteKept(fileSystem: FileSystem = FileSystem.SYSTEM) {
    fileSystem.deleteQuietly(this)
    fileSystem.deleteQuietly(part)
}
