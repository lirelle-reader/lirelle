package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.source.audiobookshelf.library.AbsRemote
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import java.util.concurrent.ConcurrentHashMap

/**
 * The manifests of the books the profile has met, kept so that the player's reading of a book needs no second
 * reading of its item. A kept one is enough for positions: a change of files is seen at the next reading of the
 * item (the player reads the manifest at each book load, and a write whose content version is not the kept one reads
 * it again). Made with the profile, and gone with it.
 */
internal class AbsManifests {

    private val kept = ConcurrentHashMap<String, AbsManifest>()

    /** Builds and keeps the manifest of [item], or nothing for an item without audio; null for that. */
    fun remember(item: AbsItemDto): AbsManifest? {
        val manifest = AbsManifest.of(item)
        if (manifest == null) kept.remove(item.id) else kept[item.id] = manifest
        return manifest
    }

    /** The manifest of the item [itemId], read from the server now and kept. */
    suspend fun read(remote: AbsRemote, itemId: String): AbsManifest? = remember(remote.api.item(itemId))

    /** The kept manifest of [itemId], else the one [read] gets. */
    suspend fun current(remote: AbsRemote, itemId: String): AbsManifest? = kept[itemId] ?: read(remote, itemId)
}
