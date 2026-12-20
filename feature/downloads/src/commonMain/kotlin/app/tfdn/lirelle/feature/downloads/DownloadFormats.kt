package app.tfdn.lirelle.feature.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.PageCount
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.ui.BookCover
import app.tfdn.lirelle.core.ui.glyph
import app.tfdn.lirelle.core.ui.resources.progress_percent
import app.tfdn.lirelle.feature.downloads.resources.Res
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_audiobook
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_cb7
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_cbr
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_cbz
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_djvu
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_narration
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_pdf
import app.tfdn.lirelle.feature.downloads.resources.downloads_format_text
import app.tfdn.lirelle.feature.downloads.resources.downloads_formats_all
import app.tfdn.lirelle.feature.downloads.resources.downloads_formats_audiobook_narration
import app.tfdn.lirelle.feature.downloads.resources.downloads_formats_text_audiobook
import app.tfdn.lirelle.feature.downloads.resources.downloads_formats_text_narration
import app.tfdn.lirelle.feature.downloads.resources.downloads_pages_of
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import app.tfdn.lirelle.core.ui.resources.Res as UiRes

/** The bar of a row: how far the user is in a book, or how far its download is. */
const val RowProgressTag = "downloads-row-progress"

private const val PercentMax = 100f

/**
 * The name of one format: "Audiobook". The text of a book read by pages is named by its file's format, which
 * [text] says: "CBZ", "PDF"; any other text is "Text".
 */
internal fun formatNameRes(format: DownloadFormat, text: TextName): StringResource = when (format) {
    DownloadFormat.Text -> when (text) {
        TextName.Text -> Res.string.downloads_format_text
        TextName.Pdf -> Res.string.downloads_format_pdf
        TextName.Cbz -> Res.string.downloads_format_cbz
        TextName.Cbr -> Res.string.downloads_format_cbr
        TextName.Cb7 -> Res.string.downloads_format_cb7
        TextName.Djvu -> Res.string.downloads_format_djvu
    }
    DownloadFormat.Audiobook -> Res.string.downloads_format_audiobook
    DownloadFormat.Narration -> Res.string.downloads_format_narration
}

/**
 * [formats] as one phrase: "Text and narration". The text is named as [text] says, alone or beside another
 * format: "CBZ", "PDF and audiobook".
 */
@Composable
internal fun formatsName(formats: Collection<DownloadFormat>, text: TextName = TextName.Text): String {
    val hasText = DownloadFormat.Text in formats
    val audiobook = DownloadFormat.Audiobook in formats
    val narration = DownloadFormat.Narration in formats
    val named = stringResource(formatNameRes(DownloadFormat.Text, text))
    return when {
        hasText && audiobook && narration -> stringResource(Res.string.downloads_formats_all, named)
        hasText && audiobook -> stringResource(Res.string.downloads_formats_text_audiobook, named)
        hasText && narration -> stringResource(Res.string.downloads_formats_text_narration, named)
        audiobook && narration -> stringResource(Res.string.downloads_formats_audiobook_narration)
        audiobook -> stringResource(Res.string.downloads_format_audiobook)
        narration -> stringResource(Res.string.downloads_format_narration)
        else -> named
    }
}

/** How far a download made of pages is, in words: "12 pages of 48", "1 page of 48": the word is of those it has. */
@Composable
internal fun pagesOf(pages: PageCount): String =
    pluralStringResource(Res.plurals.downloads_pages_of, pages.kept, pages.kept, pages.total)

/**
 * The glyphs the rest of the app uses for a text, an audiobook and a narration. A text read by pages, which
 * [text] says, has the glyph of the page reader's chip on its book's page: a comic's, a PDF's, a DjVu's.
 */
internal fun formatIcon(format: DownloadFormat, text: TextName): ImageVector = when (format) {
    DownloadFormat.Text -> text.pagedKind()?.glyph() ?: Icons.AutoMirrored.Outlined.MenuBook
    DownloadFormat.Audiobook -> Icons.Outlined.Headphones
    DownloadFormat.Narration -> Icons.Outlined.GraphicEq
}

/** What the pages of a text named so are; null for a text that is not read by pages. */
private fun TextName.pagedKind(): PagedKind? = when (this) {
    TextName.Text -> null
    TextName.Pdf -> PagedKind.Pdf
    TextName.Cbz, TextName.Cbr, TextName.Cb7 -> PagedKind.Comic
    TextName.Djvu -> PagedKind.Djvu
}

/** One glyph per format kept, each named for a screen reader: the text by what [text] says, "CBZ", "PDF". */
@Composable
internal fun FormatIcons(formats: List<DownloadFormat>, text: TextName, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        formats.forEach { format ->
            Icon(
                imageVector = formatIcon(format, text),
                contentDescription = stringResource(formatNameRes(format, text)),
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The cover the download kept, in the room of a portrait one: a square cover sits in its middle. Without a
 * kept cover, the plain tile of a book that has none.
 */
@Composable
internal fun KeptCover(address: String?, shape: CoverShape, modifier: Modifier = Modifier) {
    Box(modifier = modifier.aspectRatio(CoverShape.Portrait.widthOverHeight), contentAlignment = Alignment.Center) {
        // No title: it is beside the cover.
        BookCover(
            address,
            "",
            shape,
            modifier = Modifier.fillMaxWidth(),
            showTitleWhenMissing = false,
        )
    }
}

/** How far the user is in a book: the bar and the percentage of the other screens. */
@Composable
internal fun ReadingProgress(percent: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.testTag(RowProgressTag),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LinearProgressIndicator(
            progress = { percent / PercentMax },
            modifier = Modifier.weight(1f),
            // No dot at the end of the track: it reads as progress.
            drawStopIndicator = {},
        )
        Text(
            text = stringResource(UiRes.string.progress_percent, percent),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
