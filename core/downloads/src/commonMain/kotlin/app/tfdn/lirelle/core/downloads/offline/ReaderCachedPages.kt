package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.comics.ServedPages
import app.tfdn.lirelle.core.downloads.engine.CachedFiles
import app.tfdn.lirelle.core.downloads.engine.isKindOf
import app.tfdn.lirelle.core.downloads.engine.pageOf
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import app.tfdn.lirelle.core.session.PlatformFileSystem
import dev.zacsweers.metro.Inject
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

private const val PartSuffix = ".part"

/**
 * The page reader's cache of pages seen as a source of a kept album's pages: a page read before the book was
 * downloaded, of the version planned, is copied from there. The cache keeps its own, which it may evict
 * whenever it likes.
 */
class ReaderCachedPages(
    private val served: ServedPages,
    private val fileSystem: FileSystem = PlatformFileSystem,
) : CachedFiles {
    @Inject
    constructor(served: ServedPages) : this(served, PlatformFileSystem)

    override fun copyOf(file: PlannedFile, into: Path): Boolean {
        val page = pageOf(file) ?: return false
        val source = served.cached(page.fileId, file.version, page.index) ?: return false
        // Whole or not at all: written beside its place, then moved onto it.
        val part = (into.toString() + PartSuffix).toPath()
        return try {
            fileSystem.copy(source, part)
            // Checked as a page received is: the download keeps pictures only.
            val picture = file.kind.isKindOf(part, fileSystem)
            if (picture) fileSystem.atomicMove(part, into)
            picture
        } catch (_: IOException) {
            // The reader's cache dropped it meanwhile, or there is no room: the page is fetched.
            false
        } finally {
            fileSystem.deleteQuietly(part)
        }
    }
}
