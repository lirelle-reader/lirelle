package app.tfdn.lirelle.source.audiobookshelf.listening

import java.math.BigDecimal
import java.util.concurrent.ConcurrentHashMap

private const val SecondsPerMinute = 60
private const val SecondsPerHour = 3600

/** A bookmark's time as its id: the seconds as the server keeps them, without a trailing ".0". */
internal fun bookmarkId(seconds: Double): String = BigDecimal(seconds.toString()).stripTrailingZeros().toPlainString()

/**
 * A time as Audiobookshelf's web client writes it: `M:SS`, and `H:MM:SS` once there are hours. It is the title of a
 * bookmark made without one, where no chapter names the place.
 */
internal fun clockText(seconds: Long): String {
    val hours = seconds / SecondsPerHour
    val minutes = seconds % SecondsPerHour / SecondsPerMinute
    val rest = seconds % SecondsPerMinute
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, rest)
    } else {
        "%d:%02d".format(minutes, rest)
    }
}

/**
 * The times of the bookmarks this profile created, by the id the app gave them: the app names a bookmark by its own
 * id until the server answered, and Audiobookshelf names it by its time.
 */
internal class AbsBookmarkIds {
    private val times = ConcurrentHashMap<String, String>()

    fun remember(clientId: String, id: String) {
        times[clientId] = id
    }

    /** The time [id] names: itself when it is a time, the one a created bookmark got, else null. */
    fun timeOf(id: String): Double? = id.toDoubleOrNull() ?: times[id]?.toDoubleOrNull()
}
