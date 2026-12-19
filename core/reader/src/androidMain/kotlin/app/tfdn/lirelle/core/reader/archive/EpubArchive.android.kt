package app.tfdn.lirelle.core.reader.archive

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.ZipFile
import okio.IOException
import okio.Path

/**
 * The entries of a book, served by name. Only what the archive lists under a plain relative name
 * can be opened: nothing here ever resolves a path against the file system.
 *
 * @param maxEntryBytes the most an entry may hold once inflated, see [MaxEntryBytes].
 * @throws IOException when [file] is not a zip archive, or lists more than [MaxArchiveEntries]
 *   entries; [checkEpub] says so without throwing.
 */
actual class EpubArchive actual constructor(
    file: Path,
    private val maxEntryBytes: Long,
) : AutoCloseable, Closeable {
    private val zip = ZipFile(file.toFile())

    /** Path in the archive -> uncompressed size, directories left out. */
    actual val entries: Map<String, Long> = runCatching { listed(zip) }.onFailure { zip.close() }.getOrThrow()

    actual fun readEntry(path: String): ByteArray? {
        val stream = open(path) ?: return null
        return try {
            stream.use { input ->
                val out = ByteArrayOutputStream()
                input.copyTo(out)
                out.toByteArray()
            }
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Null when there is no such entry, or when it declares more than the bound. The path is the
     * entry's exact name: it is not normalised. An entry that holds more than the bound, whatever
     * it declares, fails with an [IOException] when the reading gets there.
     */
    fun open(path: String): InputStream? {
        val size = entries[path]
        if (size == null || size > maxEntryBytes) return null
        return try {
            zip.getEntry(path)?.let { CappedInputStream(zip.getInputStream(it), maxEntryBytes) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalStateException) {
            // Closed while the page was still asking.
            null
        }
    }

    /** From the extension; `application/octet-stream` for what a book has no business containing. */
    actual fun mediaType(path: String): String = epubMediaType(path)

    actual override fun close() = zip.close()
}

private fun listed(zip: ZipFile): Map<String, Long> {
    if (zip.size() > MaxArchiveEntries) throw IOException("More entries than a book has")
    return zip.entries().asSequence()
        .filter { !it.isDirectory && isPlainPath(it.name) }
        .associate { it.name to it.size }
}

/** Fails once more than [limit] bytes were read: an archive can inflate to far more than it declares. */
private class CappedInputStream(stream: InputStream, private val limit: Long) : FilterInputStream(stream) {
    private var count = 0L

    override fun read(): Int = super.read().also { if (it >= 0) counted(1) }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also { if (it > 0) counted(it) }

    private fun counted(bytes: Int) {
        count += bytes
        if (count > limit) throw IOException("An entry larger than a book's can be")
    }
}

/** A relative path made of real names only: no `..`, no `.`, no empty segment, no backslash. */
private fun isPlainPath(path: String): Boolean =
    '\\' !in path && path.split('/').none { it.isEmpty() || it == "." || it == ".." }
