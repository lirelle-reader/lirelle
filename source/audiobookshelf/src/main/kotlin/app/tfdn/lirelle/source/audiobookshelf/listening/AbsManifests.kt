package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.platform.PlatformConcurrentMap
import app.tfdn.lirelle.source.audiobookshelf.library.AbsRemote
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * The manifests of the books the profile has met, kept so that the player's reading of a book needs no second
 * reading of its item. A kept one is enough for positions: a change of files is seen at the next reading of the
 * item (the player reads the manifest at each book load, and a write whose content version is not the kept one reads
 * it again). Made with the profile, and gone with it.
 *
 * The player asks a book's manifest, its page and its state at the same time. They share one reading of the item: a
 * reading asked while another of the same item is on its way waits for that one, so that the item (a whole one, all
 * its files) is read once, and the state is placed on the files just read rather than on the kept ones, which may be
 * from before a change of files.
 */
class AbsManifests {

    /** An item as it was read, and its manifest; null for an item without audio. */
    private class Read(val item: AbsItemDto, val manifest: AbsManifest?)

    private val byItem = PlatformConcurrentMap<String, AbsManifest>()

    /** By item, the reading of it on its way. */
    private val reading = PlatformConcurrentMap<String, CompletableDeferred<Read>>()

    /** Builds and keeps the manifest of [item], or nothing for an item without audio; null for that. */
    internal fun remember(item: AbsItemDto): AbsManifest? {
        val manifest = AbsManifest.of(item)
        if (manifest == null) byItem.remove(item.id) else byItem[item.id] = manifest
        return manifest
    }

    /** The item [itemId] read from the server now, or by the reading of it on its way, its manifest kept. */
    internal suspend fun item(remote: AbsRemote, itemId: String): AbsItemDto = shared(remote, itemId).item

    /** The manifest of the item [itemId], read from the server now, or by the reading of it on its way, and kept. */
    internal suspend fun read(remote: AbsRemote, itemId: String): AbsManifest? = shared(remote, itemId).manifest

    /** The kept manifest of [itemId], if any: nothing is asked of the server. */
    internal fun kept(itemId: String): AbsManifest? = byItem[itemId]

    /**
     * The manifest the reading of [itemId] on its way gets, else the kept one, else the one [read] gets. When that
     * reading fails, the kept one still serves, as it would have without it.
     */
    internal suspend fun current(remote: AbsRemote, itemId: String): AbsManifest? {
        val onItsWay = reading[itemId]
        if (onItsWay != null) {
            // Whatever failed that reading, the kept manifest serves; a cancellation is this caller's own.
            val read = runCatching { awaitShared(onItsWay) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            read?.let { return it.manifest }
        }
        return byItem[itemId] ?: read(remote, itemId)
    }

    /**
     * The reading of [itemId] on its way, or a new one that the readings asked meanwhile share. A reading that fails
     * fails each of them, as it would have alone. One whose caller was cancelled is no answer: the others read the
     * item again, and the first of them leads that reading.
     */
    @Suppress("TooGenericExceptionCaught") // Rethrown: the callers sharing the reading fail as it did.
    private suspend fun shared(remote: AbsRemote, itemId: String): Read {
        while (true) {
            val mine = CompletableDeferred<Read>()
            val onItsWay = reading.putIfAbsent(itemId, mine)
            if (onItsWay != null) {
                awaitShared(onItsWay)?.let { return it }
                continue
            }
            val read = try {
                val item = remote.api.item(itemId)
                Read(item, remember(item))
            } catch (e: Throwable) {
                reading.remove(itemId, mine)
                mine.completeExceptionally(e)
                throw e
            }
            reading.remove(itemId, mine)
            mine.complete(read)
            return read
        }
    }

    /** What [onItsWay] read; null when its caller was cancelled (this caller still runs) and the item is to be read. */
    @Suppress("SwallowedException") // The leading caller's cancellation, not this one's: this one reads the item.
    private suspend fun awaitShared(onItsWay: CompletableDeferred<Read>): Read? = try {
        onItsWay.await()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    }
}
