package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal val JustNowWithin: Duration = 1.minutes

/**
 * "2 hours ago", "yesterday": [at] as seen from [now], in the device's language. A date a little ahead
 * of the device's clock (the server's) counts as now; under a minute it reads [justNow] when given.
 */
expect fun relativeTime(at: Instant, now: Instant, justNow: String? = null): String

/**
 * [relativeTime] in the middle of a sentence, "(2 hours ago)", « (il y a 2 heures) »: under a minute
 * "just now", and its first letter lower case as the language writes it there.
 */
@Composable
expect fun relativeTimeInSentence(at: Instant, now: Instant): String
