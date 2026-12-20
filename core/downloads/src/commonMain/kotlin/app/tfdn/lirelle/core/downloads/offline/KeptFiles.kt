package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import app.tfdn.lirelle.core.downloads.store.isRegularFile
import app.tfdn.lirelle.core.session.PlatformFileSystem
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

private const val PartSuffix = ".part"

private val KeptJson = Json { ignoreUnknownKeys = true }

internal fun Path.partPath(): Path = (toString() + PartSuffix).toPath()

/**
 * Whole or not at all: written beside the file, then moved onto it. What cannot be written is only not kept,
 * and nothing is once the profile closed: [folders] makes the file's folder, or refuses to.
 */
internal inline fun Path.replaceWith(folders: DownloadFolders, write: (Path) -> Boolean): Boolean {
    val fileSystem = folders.fileSystem
    val part = partPath()
    var written = false
    try {
        if (folders.make(parent) && write(part)) {
            fileSystem.atomicMove(part, this)
            written = true
        }
    } catch (_: IOException) {
        written = false
    } finally {
        if (!written) fileSystem.deleteQuietly(part)
    }
    return written
}

internal fun <T> Path.writeJson(folders: DownloadFolders, serializer: KSerializer<T>, value: T): Boolean =
    replaceWith(folders) { part ->
        folders.fileSystem.write(part) { writeUtf8(KeptJson.encodeToString(serializer, value)) }
        true
    }

/** Null when there is none, or when it no longer reads. */
internal fun <T> Path.readJson(serializer: KSerializer<T>, fileSystem: FileSystem = PlatformFileSystem): T? = try {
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

/** With what an interrupted write left beside it. */
internal fun Path.deleteKept(fileSystem: FileSystem = PlatformFileSystem) {
    fileSystem.deleteQuietly(this)
    fileSystem.deleteQuietly(partPath())
}
