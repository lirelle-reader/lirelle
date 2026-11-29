package app.tfdn.lirelle.source.audiobookshelf.listening

import kotlin.math.roundToLong

/** One track on the book's time, in milliseconds: where it starts and how long it is (null when unknown). */
internal data class AbsTrack(
    val ino: String,
    val startMs: Long,
    val durationMs: Long?,
    val sizeBytes: Long?,
    val ext: String?,
    val mtimeMs: Long?,
)

/**
 * A book's tracks on its time. Audiobookshelf writes every place in book time (the progress, the chapters, the
 * bookmarks), in seconds; the player places itself in a track. A track is found by its start: the last one that
 * starts at or before the time asked.
 */
internal class AbsTimeline(val tracks: List<AbsTrack>, val totalMs: Long) {

    /** The track [bookMs] is in, and where in it; the first track before 0, the end of the last one past it. */
    fun placeOf(bookMs: Long): Pair<AbsTrack, Long> {
        val track = tracks.lastOrNull { it.startMs <= bookMs } ?: tracks.first()
        val offset = (bookMs - track.startMs).coerceAtLeast(0)
        return track to (track.durationMs?.let { offset.coerceAtMost(it) } ?: offset)
    }

    /** The book time of [positionMs] in the track [ino]; null for a track the book does not have. */
    fun bookTimeOf(ino: String, positionMs: Long): Long? =
        tracks.firstOrNull { it.ino == ino }?.let { it.startMs + positionMs }
}

/** Seconds as the server writes them, in milliseconds. */
internal fun Double.millis(): Long = (this * MillisPerSecond).roundToLong()

/** Milliseconds as seconds, for the server. */
internal fun Long.seconds(): Double = this / MillisPerSecond.toDouble()

private const val MillisPerSecond = 1000L
