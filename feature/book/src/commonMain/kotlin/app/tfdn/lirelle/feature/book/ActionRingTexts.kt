package app.tfdn.lirelle.feature.book

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.action_listen
import app.tfdn.lirelle.feature.book.resources.action_read
import app.tfdn.lirelle.feature.book.resources.action_ring_narration
import app.tfdn.lirelle.feature.book.resources.status_listen_again
import app.tfdn.lirelle.feature.book.resources.status_listen_again_spoken
import app.tfdn.lirelle.feature.book.resources.status_offline
import app.tfdn.lirelle.feature.book.resources.status_offline_spoken
import app.tfdn.lirelle.feature.book.resources.status_read_again
import app.tfdn.lirelle.feature.book.resources.status_read_again_spoken
import app.tfdn.lirelle.feature.book.resources.status_resume
import app.tfdn.lirelle.feature.book.resources.status_resume_percent
import app.tfdn.lirelle.feature.book.resources.status_resume_percent_spoken
import app.tfdn.lirelle.feature.book.resources.status_resume_spoken
import app.tfdn.lirelle.feature.book.resources.status_start
import app.tfdn.lirelle.feature.book.resources.status_start_spoken
import app.tfdn.lirelle.feature.book.resources.status_unavailable
import app.tfdn.lirelle.feature.book.resources.status_unavailable_spoken
import org.jetbrains.compose.resources.stringResource

// ---------- What a reading action's button writes, and what a screen reader says of it ----------

/** The name of the action, under its disc. */
@Composable
internal fun ActionKind.label(): String =
    stringResource(if (this == ActionKind.Read) Res.string.action_read else Res.string.action_listen)

/** The status written under the name; null when the button says nothing more than its name. */
@Composable
internal fun ActionRingUi.statusText(): String? = when (val status = status) {
    RingStatus.None -> null
    RingStatus.Start -> stringResource(Res.string.status_start)
    RingStatus.Resume -> stringResource(Res.string.status_resume)
    is RingStatus.ResumeAt -> stringResource(Res.string.status_resume_percent, status.percent)
    RingStatus.Again -> stringResource(
        if (kind == ActionKind.Read) Res.string.status_read_again else Res.string.status_listen_again,
    )
    RingStatus.Offline -> stringResource(Res.string.status_offline)
    RingStatus.Unavailable -> stringResource(Res.string.status_unavailable)
}

/** The status as it is said aloud: in words, without the dot that separates its two parts on screen. */
@Composable
private fun ActionRingUi.spokenStatus(): String? = when (val status = status) {
    RingStatus.None -> null
    RingStatus.Start -> stringResource(Res.string.status_start_spoken)
    RingStatus.Resume -> stringResource(Res.string.status_resume_spoken)
    is RingStatus.ResumeAt -> stringResource(Res.string.status_resume_percent_spoken, status.percent)
    RingStatus.Again -> stringResource(
        if (kind == ActionKind.Read) Res.string.status_read_again_spoken else Res.string.status_listen_again_spoken,
    )
    RingStatus.Offline -> stringResource(Res.string.status_offline_spoken)
    RingStatus.Unavailable -> stringResource(Res.string.status_unavailable_spoken)
}

/**
 * What a screen reader says of the button: its name, its status, and that the reader can narrate the book,
 * which the icon alone says on screen. "Read, resume at 62%, synchronised narration available".
 */
@Composable
internal fun ActionRingUi.spoken(): String {
    val narration = if (narrated) stringResource(Res.string.action_ring_narration) else null
    return listOfNotNull(kind.label(), spokenStatus(), narration).joinToString()
}
