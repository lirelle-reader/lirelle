package app.tfdn.lirelle.wear.storage

import app.tfdn.lirelle.core.watch.WatchBookManifest
import app.tfdn.lirelle.core.watch.WatchProtocolJson
import app.tfdn.lirelle.core.watch.WatchStoredBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Okio-backed offline storage for audiobooks and read-along narrations downloaded to the Wear OS watch.
 *
 * Layout under [rootDir]:
 * - `index.json`: persisted list of completed [WatchStoredBook] summaries
 * - `books/<safeProfile>/<safeBook>/manifest.json`: full [WatchBookManifest]
 * - `books/<safeProfile>/<safeBook>/<track.filename>`: downloaded audio tracks
 * - `books/<safeProfile>/<safeBook>/<coverFilename>`: optional cover image
 */
class WatchLibraryStore(
    private val rootDir: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    @Serializable
    private data class StoredIndex(val books: List<WatchStoredBook> = emptyList())

    private val lock = Any()
    private val indexPath: Path = rootDir / "index.json"
    private val booksRoot: Path = rootDir / "books"

    private val _books = MutableStateFlow(loadIndex())
    val books: StateFlow<List<WatchStoredBook>> = _books.asStateFlow()

    fun bookDirectory(profileId: String, bookId: String): Path =
        booksRoot / sanitizeSegment(profileId) / sanitizeSegment(bookId)

    fun stagingDirectory(transferId: String): Path =
        rootDir / "staging" / sanitizeSegment(transferId)

    fun readManifest(profileId: String, bookId: String): WatchBookManifest? = synchronized(lock) {
        val manifestPath = bookDirectory(profileId, bookId) / ManifestFilename
        if (!fileSystem.exists(manifestPath)) return null
        try {
            val text = fileSystem.read(manifestPath) { readUtf8() }
            WatchProtocolJson.decodeFromString<WatchBookManifest>(text)
        } catch (_: Exception) {
            null
        }
    }

    /** Moves a fully downloaded staging directory into the book's final location and updates `index.json`. */
    fun commitCompletedBook(
        stagingDir: Path,
        manifest: WatchBookManifest,
        totalBytes: Long,
        nowEpochMs: Long,
    ): WatchStoredBook = synchronized(lock) {
        val targetDir = bookDirectory(manifest.profileId, manifest.bookId)
        fileSystem.createDirectories(targetDir.parent ?: booksRoot)
        if (fileSystem.exists(targetDir)) {
            fileSystem.deleteRecursively(targetDir)
        }
        fileSystem.atomicMove(stagingDir, targetDir)
        val manifestPath = targetDir / ManifestFilename
        writeTextAtomic(fileSystem, manifestPath, WatchProtocolJson.encodeToString(manifest))

        val durationMs = manifest.tracks.sumOf { it.durationMs }
        val stored = WatchStoredBook(
            profileId = manifest.profileId,
            bookId = manifest.bookId,
            title = manifest.title,
            authors = manifest.authors,
            kind = manifest.kind,
            totalBytes = totalBytes,
            durationMs = durationMs,
            positionMs = manifest.initialPositionMs,
            updatedAtEpochMs = nowEpochMs,
        )
        val updated = _books.value.filterNot {
            it.profileId == manifest.profileId && it.bookId == manifest.bookId
        } + stored
        persistIndexLocked(updated)
        stored
    }

    fun updatePosition(profileId: String, bookId: String, positionMs: Long, nowEpochMs: Long) = synchronized(lock) {
        val updated = _books.value.map { book ->
            if (book.profileId == profileId && book.bookId == bookId) {
                book.copy(positionMs = positionMs, updatedAtEpochMs = nowEpochMs)
            } else {
                book
            }
        }
        persistIndexLocked(updated)
    }

    fun deleteBook(profileId: String, bookId: String) = synchronized(lock) {
        val dir = bookDirectory(profileId, bookId)
        if (fileSystem.exists(dir)) {
            fileSystem.deleteRecursively(dir)
        }
        val updated = _books.value.filterNot { it.profileId == profileId && it.bookId == bookId }
        persistIndexLocked(updated)
    }

    fun deleteAll() = synchronized(lock) {
        if (fileSystem.exists(booksRoot)) {
            fileSystem.deleteRecursively(booksRoot)
        }
        persistIndexLocked(emptyList())
    }

    fun usedStorageBytes(): Long = synchronized(lock) {
        _books.value.sumOf { it.totalBytes }
    }

    private fun loadIndex(): List<WatchStoredBook> {
        if (!fileSystem.exists(indexPath)) return emptyList()
        return try {
            val text = fileSystem.read(indexPath) { readUtf8() }
            WatchProtocolJson.decodeFromString<StoredIndex>(text).books
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistIndexLocked(books: List<WatchStoredBook>) {
        fileSystem.createDirectories(rootDir)
        writeTextAtomic(fileSystem, indexPath, WatchProtocolJson.encodeToString(StoredIndex(books)))
        _books.value = books
    }

    companion object {
        private const val ManifestFilename = "manifest.json"
        private val SafeChars = Regex("[^A-Za-z0-9._-]")

        internal fun sanitizeSegment(raw: String): String =
            raw.trim().replace(SafeChars, "_").ifEmpty { "default" }
    }
}

private fun writeTextAtomic(fileSystem: FileSystem, path: Path, text: String) {
    val tmp = path.parent?.let { it / "${path.name}.tmp" } ?: "${path.name}.tmp".toPath()
    fileSystem.write(tmp) { writeUtf8(text) }
    try {
        fileSystem.atomicMove(tmp, path)
    } catch (_: IOException) {
        if (fileSystem.exists(path)) fileSystem.delete(path)
        fileSystem.atomicMove(tmp, path)
    }
}
