package app.tfdn.lirelle.feature.player

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.audio.timeline.CreditsLine
import app.tfdn.lirelle.core.audio.timeline.Shortened
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import app.tfdn.lirelle.feature.player.resources.Res
import app.tfdn.lirelle.feature.player.resources.player_book_chapter
import app.tfdn.lirelle.feature.player.resources.player_book_left
import app.tfdn.lirelle.feature.player.resources.player_book_part
import app.tfdn.lirelle.feature.player.resources.player_book_percent
import app.tfdn.lirelle.feature.player.resources.player_credits_both
import app.tfdn.lirelle.feature.player.resources.player_credits_narrators
import app.tfdn.lirelle.feature.player.resources.player_duration_hours
import app.tfdn.lirelle.feature.player.resources.player_duration_minutes
import app.tfdn.lirelle.feature.player.resources.player_joined
import app.tfdn.lirelle.feature.player.resources.player_names_others
import app.tfdn.lirelle.feature.player.resources.player_names_two
import app.tfdn.lirelle.feature.player.resources.player_speed_value
import kotlin.math.floor
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val MillisPerSecond = 1_000L
private const val SecondsPerMinute = 60L
private const val MinutesPerHour = 60L
private const val MillisPerMinute = MillisPerSecond * SecondsPerMinute

/** "Anne Verlaine · read by Thomas Rivière" (spec 5.1); null when the line is not shown. */
@Composable
internal fun creditsText(credits: CreditsLine): String? = when (credits) {
    is CreditsLine.AuthorsAndNarrators ->
        stringResource(Res.string.player_credits_both, namesText(credits.authors), namesText(credits.narrators))
    is CreditsLine.AuthorsOnly -> namesText(credits.authors)
    is CreditsLine.NarratorsOnly -> stringResource(Res.string.player_credits_narrators, namesText(credits.narrators))
    CreditsLine.None -> null
}

/** "Anne Verlaine", "Anne Verlaine and Paul Ardent", "Anne Verlaine and 2 others". */
@Composable
private fun namesText(names: Shortened): String = when {
    names.second != null -> stringResource(Res.string.player_names_two, names.first, names.second.orEmpty())
    names.others > 0 -> pluralStringResource(Res.plurals.player_names_others, names.others, names.first, names.others)
    else -> names.first
}

/** "12:04", "1:02:03": a time on a clock, to the second below. */
internal fun clockTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / MillisPerSecond
    val hours = seconds / (SecondsPerMinute * MinutesPerHour)
    val minutes = seconds / SecondsPerMinute % MinutesPerHour
    val rest = seconds % SecondsPerMinute
    val secStr = rest.toString().padStart(2, '0')
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:$secStr"
    } else {
        "$minutes:$secStr"
    }
}

/** "23 min", "9 h 12": a time left, to the minute above, so that it reads 0 only once it is over. */
@Composable
internal fun durationText(ms: Long): String {
    val minutes = minutesLeft(ms)
    return if (minutes < MinutesPerHour) {
        stringResource(Res.string.player_duration_minutes, minutes.toInt())
    } else {
        val hours = (minutes / MinutesPerHour).toInt()
        val rem = (minutes % MinutesPerHour).toInt().toString().padStart(2, '0')
        stringResource(Res.string.player_duration_hours, hours, rem)
    }
}

/** The minutes [durationText] shows: rounded up. */
private fun minutesLeft(ms: Long): Long = (ms.coerceAtLeast(0) + MillisPerMinute - 1) / MillisPerMinute

/** "1.25×", « 1,25× »: the speed with the decimal mark of the language, without trailing zeros. */
@Composable
internal fun speedText(speed: Float): String = stringResource(Res.string.player_speed_value, formatSpeedNumber(speed))

/**
 * "Chapter 12 of 48 · 37% · 9 h 12 left", "Part 12 of 48 · …" for a book in parts: what is known of it, what is
 * not left out; null when nothing is known.
 */
@Composable
internal fun bookLineText(state: PlayerUiState): String? {
    val place = if (state.inParts) Res.string.player_book_part else Res.string.player_book_chapter
    val parts = listOfNotNull(
        state.chapterCount.takeIf { it > 0 }?.let { stringResource(place, state.chapterIndex + 1, it) },
        state.bookPercent?.let { stringResource(Res.string.player_book_percent, floor(it).toInt()) },
        state.bookTimeLeftMs?.let {
            pluralStringResource(Res.plurals.player_book_left, minutesLeft(it).toInt(), durationText(it))
        },
    )
    if (parts.isEmpty()) return null
    var line = parts.first()
    parts.drop(1).forEach { line = stringResource(Res.string.player_joined, line, it) }
    return line
}
