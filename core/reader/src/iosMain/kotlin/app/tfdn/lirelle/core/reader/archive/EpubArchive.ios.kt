package app.tfdn.lirelle.core.reader.archive

import okio.Buffer
import okio.BufferedSource
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import okio.use

private const val ChunkBytes = 8192L

actual class EpubArchive actual constructor(
    file: Path,
    private val maxEntryBytes: Long,
) : AutoCloseable {
    private val zip = FileSystem.SYSTEM.openZip(file)
    private var closed = false

    actual val entries: Map<String, Long> = runCatching { listed(zip) }.onFailure { zip.close() }.getOrThrow()

    actual fun readEntry(path: String): ByteArray? {
        if (closed) return null
        val size = entries[path]
        if (size == null || size > maxEntryBytes) return null
        return try {
            zip.source("/$path".toPath()).buffer().use { readCapped(it) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun readCapped(source: BufferedSource): ByteArray? {
        val out = Buffer()
        val chunk = Buffer()
        var total = 0L
        while (true) {
            val read = source.read(chunk, ChunkBytes)
            if (read == -1L) break
            total += read
            if (total > maxEntryBytes) return null
            out.write(chunk, read)
        }
        return out.readByteArray()
    }

    actual fun mediaType(path: String): String = epubMediaType(path)

    actual override fun close() {
        if (!closed) {
            closed = true
            zip.close()
        }
    }
}

private fun listed(zip: FileSystem): Map<String, Long> {
    val root = "/".toPath()
    val result = linkedMapOf<String, Long>()
    for (path in zip.listRecursively(root)) {
        val meta = zip.metadataOrNull(path)
        val name = path.toString().removePrefix("/")
        if (meta != null && !meta.isDirectory && isPlainArchivePath(name)) {
            result[name] = meta.size ?: 0L
            if (result.size > MaxArchiveEntries) throw IOException("More entries than a book has")
        }
    }
    return result
}

private fun isPlainArchivePath(path: String): Boolean =
    '\\' !in path && path.split('/').none { it.isEmpty() || it == "." || it == ".." }
