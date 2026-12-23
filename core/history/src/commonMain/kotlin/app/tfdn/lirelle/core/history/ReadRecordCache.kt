package app.tfdn.lirelle.core.history

import app.tfdn.lirelle.core.history.model.ReadRecord
import app.tfdn.lirelle.core.ids.ReadId
import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.ids.platform.PlatformLock
import app.tfdn.lirelle.core.ids.platform.withLock
import app.tfdn.lirelle.core.session.profile.ProfileScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private const val MaxRecords = 200

/** A read whose rating changed; [stars] is null when it was cleared. */
data class RatingUpdate(val id: ReadId, val stars: Float?)

/**
 * The records of the last pages loaded, so that a read's detail opens without a request. Bounded. One per
 * profile: what one account read is never there for another.
 */
@Inject
@SingleIn(ProfileScope::class)
class ReadRecordCache {

    private val lock = PlatformLock()
    private val records = LinkedHashMap<ReadId, ReadRecord>()

    private val mutableRatingUpdates = MutableSharedFlow<RatingUpdate>(extraBufferCapacity = 16)
    private val mutableRemovals = MutableSharedFlow<ReadId>(extraBufferCapacity = 16)

    /** The rating changes of cached reads, so a list showing them can follow. */
    val ratingUpdates: SharedFlow<RatingUpdate> = mutableRatingUpdates.asSharedFlow()

    /** The reads deleted from history, so the list and summary can reload. */
    val removals: SharedFlow<ReadId> = mutableRemovals.asSharedFlow()

    fun put(list: List<ReadRecord>) = lock.withLock {
        list.forEach {
            records.remove(it.id)
            records[it.id] = it
            while (records.size > MaxRecords) {
                records.remove(records.keys.first())
            }
        }
    }

    fun get(id: ReadId): ReadRecord? = lock.withLock { records[id] }

    /** Sets the rating of a cached read and announces it. Does nothing when [id] is not cached. */
    fun updateRating(id: ReadId, stars: Float?) {
        lock.withLock {
            val record = records[id] ?: return
            records[id] = record.copy(rating = stars)
        }
        mutableRatingUpdates.tryEmit(RatingUpdate(id, stars))
    }

    /** Updates a cached read's CAWPILE rating, optionally also updating and announcing its stars. */
    fun updateCawpile(id: ReadId, cawpile: CawpileRating?, stars: Float?, updateStars: Boolean) {
        lock.withLock {
            val record = records[id] ?: return
            records[id] = if (updateStars) {
                record.copy(rating = stars, cawpile = cawpile)
            } else {
                record.copy(cawpile = cawpile)
            }
        }
        if (updateStars) mutableRatingUpdates.tryEmit(RatingUpdate(id, stars))
    }

    /** Drops [id] from the cache if present and announces its removal from reading history. */
    fun remove(id: ReadId) {
        lock.withLock { records.remove(id) }
        mutableRemovals.tryEmit(id)
    }
}
