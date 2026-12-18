package app.tfdn.lirelle.source.audiobookshelf.listening

private const val SecondsPerMinute = 60
private const val SecondsPerHour = 3600
private const val TwoDigits = 2

/** A bookmark's time as its id: the seconds as the server keeps them, without a trailing ".0". */
internal fun bookmarkId(seconds: Double): String {
    if (seconds == 0.0) return "0"
    if (!seconds.isFinite()) return seconds.toString()
    val raw = seconds.toString()
    val negative = raw.startsWith('-')
    val unsigned = if (negative) raw.substring(1) else raw
    val eIndex = unsigned.indexOfFirst { it == 'E' || it == 'e' }
    val mantissa = if (eIndex >= 0) unsigned.substring(0, eIndex) else unsigned
    val exp = if (eIndex >= 0) unsigned.substring(eIndex + 1).toInt() else 0
    val dotIndex = mantissa.indexOf('.')
    val digits = if (dotIndex >= 0) mantissa.removeRange(dotIndex, dotIndex + 1) else mantissa
    val intDigits = (if (dotIndex >= 0) dotIndex else mantissa.length) + exp
    val plain = when {
        intDigits <= 0 -> "0." + "0".repeat(-intDigits) + digits
        intDigits >= digits.length -> digits + "0".repeat(intDigits - digits.length)
        else -> digits.substring(0, intDigits) + "." + digits.substring(intDigits)
    }
    val trimmed = if ('.' in plain) plain.trimEnd('0').trimEnd('.') else plain
    return if (negative) "-$trimmed" else trimmed
}

/**
 * A time as Audiobookshelf's web client writes it: `M:SS`, and `H:MM:SS` once there are hours. It is the title of a
 * bookmark made without one, where no chapter names the place.
 */
internal fun clockText(seconds: Long): String {
    val hours = seconds / SecondsPerHour
    val minutes = seconds % SecondsPerHour / SecondsPerMinute
    val rest = seconds % SecondsPerMinute
    val mm = minutes.toString().padStart(TwoDigits, '0')
    val ss = rest.toString().padStart(TwoDigits, '0')
    return if (hours > 0) "$hours:$mm:$ss" else "$minutes:$ss"
}
