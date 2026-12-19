package app.tfdn.lirelle.core.ui.journal

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.journal_position_percent

private const val SecondsPerHour = 3600
private const val SecondsPerMinute = 60

/** State for the shared create/edit reading journal modal. */
data class JournalEditorState(
    val clientId: String,
    val isEditing: Boolean,
    val body: String = "",
    val quote: String = "",
    val quoteExpanded: Boolean = false,
    val capturedChapter: String? = null,
    val capturedPercent: Double? = null,
    val capturedSeconds: Double? = null,
    val capturedCfi: String? = null,
    val saving: Boolean = false,
    val error: Boolean = false,
) {
    val canSave: Boolean get() = !saving && body.trim().isNotEmpty()
}

/** Formats a captured reading/listening position as a concise percentage or elapsed time label. */
@Composable
fun formatJournalPosition(
    percent: Double?,
    seconds: Double?,
    preferTime: Boolean = false,
): String? {
    val timeText = formatJournalSeconds(seconds)
    if (preferTime && timeText != null) return timeText
    if (percent != null) {
        return stringResource(Res.string.journal_position_percent, percent.roundToInt())
    }
    return timeText
}

private fun formatJournalSeconds(seconds: Double?): String? {
    if (seconds == null || seconds <= 0.0) return null
    val total = seconds.roundToInt()
    val hours = total / SecondsPerHour
    val minutes = (total % SecondsPerHour) / SecondsPerMinute
    return if (hours > 0) "${hours}h ${minutes.toString().padStart(2, '0')}" else "$minutes min"
}
