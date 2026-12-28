package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import app.tfdn.lirelle.core.downloads.store.fileSize
import app.tfdn.lirelle.core.downloads.store.isRegularFile
import app.tfdn.lirelle.core.session.PlatformFileSystem
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

private const val VersionSuffix = ".version"
private const val ResumeSuffix = ".resume"

/**
 * A file while it is received: [part], beside its place [target], and beside the part a small file
 * holding the version the part belongs to. A file with the target's name is always a whole file.
 */
internal class PartFile(
    val target: Path,
    val part: Path,
    private val fileSystem: FileSystem = PlatformFileSystem,
) {
    private val version = (part.toString() + VersionSuffix).toPath()
    internal val resume: Path = (part.toString() + ResumeSuffix).toPath()

    /**
     * How many bytes of [file] are there to go on from. What cannot be gone on from is removed:
     * a part of another version, one whose version nobody wrote down, one of a file without ranges.
     */
    fun resumableBytes(file: PlannedFile): Long {
        val kept = file.resumable && fileSystem.isRegularFile(part) && fileSystem.isRegularFile(version) &&
            fileSystem.read(version) { readUtf8() } == file.version.orEmpty()
        if (!kept) discard()
        return if (kept) fileSystem.fileSize(part) else 0L
    }

    /**
     * An empty part of [version], its directory made by [folders]: when it is not to be made any more, the
     * profile having closed, the part cannot be written, as on a device that refuses it.
     */
    fun begin(version: String?, folders: DownloadFolders) {
        if (!folders.make(target.parent)) throw IOException("No folder for ${target.name}")
        fileSystem.write(this.version) { writeUtf8(version.orEmpty()) }
        fileSystem.write(part) { }
    }

    fun discard() {
        fileSystem.deleteQuietly(part)
        fileSystem.deleteQuietly(version)
        fileSystem.deleteQuietly(resume)
    }

    /** The part becomes the file, in one step. */
    fun complete() {
        fileSystem.atomicMove(part, target)
        fileSystem.deleteQuietly(version)
        fileSystem.deleteQuietly(resume)
    }
}
