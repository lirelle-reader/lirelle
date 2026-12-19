package app.tfdn.lirelle.core.ui

import androidx.annotation.StringRes
import app.tfdn.lirelle.core.library.model.SeriesUnit

/** Heading resource for "Next in series" prompts in the EPUB, audio, and comic end panels. */
@StringRes
fun nextInSeriesHeadingRes(unit: SeriesUnit?): Int = when (unit) {
    SeriesUnit.Chapter -> R.string.next_in_series_chapter
    SeriesUnit.Issue -> R.string.next_in_series_issue
    SeriesUnit.Volume, null -> R.string.next_in_series_volume
}
