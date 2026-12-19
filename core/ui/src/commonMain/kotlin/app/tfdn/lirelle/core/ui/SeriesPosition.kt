package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.library.model.NextVolume
import app.tfdn.lirelle.core.library.model.SeriesRef
import app.tfdn.lirelle.core.library.model.SeriesUnit
import app.tfdn.lirelle.core.library.model.titleContainsPositionToken
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.book_series_unit_chapter_description
import app.tfdn.lirelle.core.ui.resources.book_series_unit_chapter_in_volume_description
import app.tfdn.lirelle.core.ui.resources.book_series_unit_issue_description
import app.tfdn.lirelle.core.ui.resources.book_series_unit_issue_in_volume_description
import app.tfdn.lirelle.core.ui.resources.book_series_unit_volume_description
import app.tfdn.lirelle.core.ui.resources.book_series_volume
import app.tfdn.lirelle.core.ui.resources.book_volume_description
import app.tfdn.lirelle.core.ui.resources.next_in_series_chapter
import app.tfdn.lirelle.core.ui.resources.next_in_series_issue
import app.tfdn.lirelle.core.ui.resources.next_in_series_volume
import app.tfdn.lirelle.core.ui.resources.series_name_with_token
import app.tfdn.lirelle.core.ui.resources.series_token_with_title
import app.tfdn.lirelle.core.ui.resources.series_unit_chapter_in_volume_token
import app.tfdn.lirelle.core.ui.resources.series_unit_chapter_token
import app.tfdn.lirelle.core.ui.resources.series_unit_issue_in_volume_token
import app.tfdn.lirelle.core.ui.resources.series_unit_issue_token
import app.tfdn.lirelle.core.ui.resources.series_unit_volume_token
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private fun String?.cleanToken(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Compact pill shown over a cover in series contexts:
 * - Unclassified (`unit == null`): bare index (`"3"`, `"2.5"`), unchanged from pre-3.11.0 behaviour.
 * - Volume: `"Vol. 3"`.
 * - Chapter: `"Ch. 84"`, or `"Vol. 2 · Ch. 5"` when a run (`volumeIndex`) is present.
 * - Issue: `"#12"`, or `"v2 #12"` when a run (`volumeIndex`) is present.
 */
@Composable
fun seriesCoverBadge(
    index: String?,
    unit: SeriesUnit? = null,
    volumeIndex: String? = null,
): String? {
    val cleanIndex = index.cleanToken() ?: return null
    val run = volumeIndex.cleanToken()
    return when (unit) {
        null -> cleanIndex
        SeriesUnit.Volume -> stringResource(Res.string.series_unit_volume_token, cleanIndex)
        SeriesUnit.Chapter -> if (run != null) {
            stringResource(Res.string.series_unit_chapter_in_volume_token, run, cleanIndex)
        } else {
            stringResource(Res.string.series_unit_chapter_token, cleanIndex)
        }
        SeriesUnit.Issue -> if (run != null) {
            stringResource(Res.string.series_unit_issue_in_volume_token, run, cleanIndex)
        } else {
            stringResource(Res.string.series_unit_issue_token, cleanIndex)
        }
    }
}

/**
 * Full series label for book headers, list rows, and reader bars:
 * - Unclassified: `"Dune #3"` (EN) / `"Dune nº 3"` (FR), or bare name without an index.
 * - Classified: `"Frieren · Vol. 3"`, `"Frieren · Ch. 84"`, `"Batman · v2 #12"`.
 */
@Composable
fun seriesNameWithPosition(series: SeriesRef): String {
    val cleanIndex = series.index.cleanToken() ?: return series.name
    val unit = series.unit ?: return stringResource(Res.string.book_series_volume, series.name, cleanIndex)
    val token = seriesCoverBadge(cleanIndex, unit, series.volumeIndex) ?: return series.name
    return stringResource(Res.string.series_name_with_token, series.name, token)
}

/** Spoken TalkBack description for a book's position in its series. */
@Composable
fun seriesPositionSpoken(
    index: String?,
    unit: SeriesUnit? = null,
    volumeIndex: String? = null,
): String? {
    val cleanIndex = index.cleanToken() ?: return null
    val run = volumeIndex.cleanToken()
    return when (unit) {
        null -> stringResource(Res.string.book_volume_description, cleanIndex)
        SeriesUnit.Volume -> stringResource(Res.string.book_series_unit_volume_description, cleanIndex)
        SeriesUnit.Chapter -> if (run != null) {
            stringResource(Res.string.book_series_unit_chapter_in_volume_description, run, cleanIndex)
        } else {
            stringResource(Res.string.book_series_unit_chapter_description, cleanIndex)
        }
        SeriesUnit.Issue -> if (run != null) {
            stringResource(Res.string.book_series_unit_issue_in_volume_description, run, cleanIndex)
        } else {
            stringResource(Res.string.book_series_unit_issue_description, cleanIndex)
        }
    }
}

/** Heading resource for "Next in series" prompts in the EPUB, audio, and comic end panels. */
fun nextInSeriesHeadingStringRes(unit: SeriesUnit?): StringResource = when (unit) {
    SeriesUnit.Chapter -> Res.string.next_in_series_chapter
    SeriesUnit.Issue -> Res.string.next_in_series_issue
    SeriesUnit.Volume, null -> Res.string.next_in_series_volume
}

/**
 * Subtitle shown for a [NextVolume] in end panels:
 * - When [NextVolume.unit] is null, keeps the bare title as before.
 * - When [NextVolume.unit] and [NextVolume.seriesIndex] are set, prefixes `<token> · <title>` unless
 *   the title already contains the token (or returns `<token>` alone when the server omitted a title).
 */
@Composable
fun nextInSeriesSubtitle(next: NextVolume): String? {
    val title = next.title.cleanToken()
    val token = next.unit?.let { seriesCoverBadge(next.seriesIndex, it, next.volumeIndex) }
    return when {
        token == null -> title
        title == null -> token
        titleContainsPositionToken(title, token) -> title
        else -> stringResource(Res.string.series_token_with_title, token, title)
    }
}
