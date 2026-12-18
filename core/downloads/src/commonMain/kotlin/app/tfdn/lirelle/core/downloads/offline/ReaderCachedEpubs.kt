package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.downloads.engine.CachedFiles
import app.tfdn.lirelle.core.downloads.engine.wholeFileOf
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import app.tfdn.lirelle.core.reader.cache.CachedBookKey
import app.tfdn.lirelle.core.reader.cache.ReaderCache
import app.tfdn.lirelle.core.session.PlatformFileSystem
import dev.zacsweers.metro.Inject
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

private const val PartSuffix = ".part"

/**
 * The readers' cache of whole files as a source of texts, an EPUB, a Kindle book, a FictionBook or a PDF: a
 * book read before it was downloaded, in the version planned, is copied from there. The cache keeps its own
 * file, which it may evict whenever it likes.
 */
class ReaderCachedEpubs internal constructor(
    private val cache: ReaderCache,
    private val fileSystem: FileSystem = PlatformFileSystem,
) : CachedFiles {
    @Inject
    constructor(cache: ReaderCache) : this(cache, PlatformFileSystem)

    override fun copyOf(file: PlannedFile, into: Path): Boolean {
        val fileId = wholeFileOf(file) ?: return false
        val source = cache.cached(CachedBookKey(fileId, file.version)) ?: return false
        // Whole or not at all: written beside its place, then moved onto it.
        val part = (into.toString() + PartSuffix).toPath()
        return try {
            fileSystem.copy(source, part)
            fileSystem.atomicMove(part, into)
            true
        } catch (_: IOException) {
            // The cache dropped it meanwhile, or there is no room: the file is fetched.
            false
        } finally {
            fileSystem.deleteQuietly(part)
        }
    }
}
