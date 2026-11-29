package app.tfdn.lirelle.source.audiobookshelf.testing

import app.tfdn.lirelle.source.audiobookshelf.reading.AbsEbookSightStore
import app.tfdn.lirelle.source.audiobookshelf.reading.StoredEbookSight

/** The profile's storage of what it knows of its ebooks' places, in memory: it outlives a reader made again. */
internal class MemoryEbookSights : AbsEbookSightStore {
    @Volatile
    var stored: List<StoredEbookSight> = emptyList()

    override suspend fun read(): List<StoredEbookSight> = stored

    override suspend fun write(sights: List<StoredEbookSight>) {
        stored = sights
    }
}
