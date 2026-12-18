package app.tfdn.lirelle.core.session.profile

import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import app.tfdn.lirelle.core.session.PlatformFileSystem
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * The pictures of the profiles' accounts, kept on the device. Device data, not a profile's: the avatar of a
 * profile that sleeps is shown in the list of profiles while none of its objects exist, so its picture cannot
 * live in what only those objects reach. The open profile fetches its own picture and hands it over here.
 */
interface ProfileAvatars {
    /**
     * The picture kept for [profileId], or null; follows what is kept. A picture that replaced another is
     * told as a [KeptPicture] that does not equal the one before, although its path is the same: who
     * shows it loads it again.
     */
    fun picture(profileId: String): Flow<KeptPicture?>

    /** The `avatarUrl` the kept picture was fetched for; null when none is kept. */
    suspend fun keptFor(profileId: String): String?

    /**
     * Keeps [bytes] as the picture of [profileId], fetched for [avatarUrl]. The picture itself is written
     * whole or not at all; what it was fetched for is written after it.
     *
     * @throws IOException when something could not be written. Either the picture kept before is still there,
     *   untouched, and nothing is told; or the new picture is in place and told to who follows [picture],
     *   while [keptFor] does not say [avatarUrl] — it says the one of the picture before, or nothing —, so
     *   that the caller fetches it again.
     */
    suspend fun keep(profileId: String, avatarUrl: String, bytes: ByteArray)

    suspend fun delete(profileId: String)

    /**
     * Deletes the pictures of every id not in [listed], and what a write that was cut short left behind
     * (the `.tmp` files), whoever it was for.
     */
    suspend fun sweep(listed: Set<String>)
}

/**
 * A kept picture as [ProfileAvatars.picture] tells it: the path, and which of the pictures written there in
 * this process it is. The path of a profile's picture never changes, and two plain paths of one place are
 * equal: a state or a flow would not tell the second, and nothing would show the new picture. Two of these
 * are equal only when no picture was written between them.
 *
 * @property version changes each time a picture is written for the profile; means nothing across processes.
 */
data class KeptPicture(val path: Path, val version: Long = 0L)

/**
 * [ProfileAvatars] in [folder], which is the device's and no profile's: one file named by the profile's id,
 * and beside it `<id>.for`, which holds the `avatarUrl` the picture was fetched for.
 *
 * A picture is written beside its place and renamed into it, the picture before its `.for`: an interruption,
 * or a `.for` that cannot be put in its place, leaves the old picture, or the new one still said to be the
 * old one's — which is then fetched again — never a picture cut short, nor an old picture said to be the new
 * one. Writes run one at a time, on [io].
 */
class FileProfileAvatars(
    private val folder: Path,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val fileSystem: FileSystem = PlatformFileSystem,
) : ProfileAvatars {

    /** One at a time: a sweep deletes what a write cut short left, and must not take a write under way for it. */
    private val writing = Mutex()

    /** Counts the writes of this process; each change wakes who follows a picture. */
    private val changes = MutableStateFlow(0L)

    /** For each profile written to in this process, the count at its last picture. */
    private val versions = PlatformConcurrentMap<String, Long>()

    override fun picture(profileId: String): Flow<KeptPicture?> =
        changes.map { kept(profileId) }.distinctUntilChanged().flowOn(io)

    private fun kept(profileId: String): KeptPicture? =
        pictureOf(profileId).takeIf { fileSystem.isRegularFile(it) }?.let { KeptPicture(it, versions[profileId] ?: 0L) }

    override suspend fun keptFor(profileId: String): String? = withContext(io) {
        val told = forOf(profileId)
        if (fileSystem.isRegularFile(pictureOf(profileId)) && fileSystem.isRegularFile(told)) {
            runCatching { fileSystem.read(told) { readUtf8() } }.getOrNull()
        } else {
            null
        }
    }

    override suspend fun keep(profileId: String, avatarUrl: String, bytes: ByteArray) = write {
        fileSystem.createDirectories(folder)
        val picture = folder / (profileId + Unfinished)
        val told = folder / (profileId + ForSuffix + Unfinished)
        try {
            fileSystem.write(picture) { write(bytes) }
            fileSystem.write(told) { writeUtf8(avatarUrl) }
            picture.moveTo(pictureOf(profileId))
            // As soon as the picture is there, whatever becomes of its `.for`: who shows it loads the new one.
            versions[profileId] = changes.value + 1
            told.moveTo(forOf(profileId))
        } finally {
            fileSystem.deleteQuietly(picture)
            fileSystem.deleteQuietly(told)
        }
    }

    override suspend fun delete(profileId: String) = write {
        // Its `.for` first: a picture left without it is not said to be anybody's, and is fetched again.
        fileSystem.deleteQuietly(forOf(profileId))
        fileSystem.deleteQuietly(pictureOf(profileId))
        versions.remove(profileId)
    }

    override suspend fun sweep(listed: Set<String>) = write {
        fileSystem.listOrNull(folder).orEmpty()
            .filter { it.name.endsWith(Unfinished) || it.name.substringBefore('.') !in listed }
            .forEach { fileSystem.deleteQuietly(it) }
        versions.keys.toList().filter { it !in listed }.forEach(versions::remove)
    }

    /** Runs [change] alone and off the caller's thread, then tells that the pictures changed. */
    private suspend fun write(change: () -> Unit) = withContext(io) {
        writing.withLock {
            try {
                change()
            } finally {
                changes.value += 1
            }
        }
    }

    private fun pictureOf(profileId: String): Path = folder / profileId

    private fun forOf(profileId: String): Path = folder / (profileId + ForSuffix)

    private fun Path.moveTo(place: Path) {
        try {
            fileSystem.atomicMove(this, place)
        } catch (failure: IOException) {
            throw IOException("A profile's picture could not be put in its place", failure)
        }
    }

    private companion object {
        const val ForSuffix = ".for"

        /** Ends the name of what is being written; no profile's id holds a dot. */
        const val Unfinished = ".tmp"
    }
}

private fun FileSystem.isRegularFile(path: Path): Boolean = metadataOrNull(path)?.isRegularFile == true

private fun FileSystem.deleteQuietly(path: Path) {
    try {
        delete(path, mustExist = false)
    } catch (_: IOException) {
        // Best-effort cleanup; callers tolerate leftover files on failed writes or deletes.
    }
}
