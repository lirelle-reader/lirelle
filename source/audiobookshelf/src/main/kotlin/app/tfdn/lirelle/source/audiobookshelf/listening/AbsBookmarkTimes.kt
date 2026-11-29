package app.tfdn.lirelle.source.audiobookshelf.listening

import java.math.BigDecimal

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
