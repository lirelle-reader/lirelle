package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.relative_just_now
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSDate
import platform.Foundation.NSRelativeDateTimeFormatter
import platform.Foundation.dateWithTimeIntervalSince1970

private const val MillisPerSecond = 1000.0

actual fun relativeTime(at: Instant, now: Instant, justNow: String?): String {
    val then = minOf(at, now)
    if (justNow != null && (now - then) < JustNowWithin) return justNow
    val thenDate = NSDate.dateWithTimeIntervalSince1970(then.toEpochMilliseconds().toDouble() / MillisPerSecond)
    val nowDate = NSDate.dateWithTimeIntervalSince1970(now.toEpochMilliseconds().toDouble() / MillisPerSecond)
    val formatter = NSRelativeDateTimeFormatter()
    return formatter.localizedStringForDate(thenDate, relativeToDate = nowDate)
}

@Composable
actual fun relativeTimeInSentence(at: Instant, now: Instant): String =
    relativeTime(at, now, stringResource(Res.string.relative_just_now)).replaceFirstChar { it.lowercase() }
