package app.tfdn.lirelle.core.ui

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.relative_just_now
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource

actual fun relativeTime(at: Instant, now: Instant, justNow: String?): String {
    val then = minOf(at, now)
    if (justNow != null && (now - then) < JustNowWithin) return justNow
    return DateUtils.getRelativeTimeSpanString(
        then.toEpochMilliseconds(),
        now.toEpochMilliseconds(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
}

@Composable
actual fun relativeTimeInSentence(at: Instant, now: Instant): String {
    val locale = LocalConfiguration.current.locales[0]
    return relativeTime(at, now, stringResource(Res.string.relative_just_now)).replaceFirstChar { it.lowercase(locale) }
}
