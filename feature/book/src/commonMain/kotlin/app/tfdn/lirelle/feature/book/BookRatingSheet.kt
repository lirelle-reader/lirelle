package app.tfdn.lirelle.feature.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.core.ui.StarRatingClearTag
import app.tfdn.lirelle.core.ui.StarRatingInput
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.resources.star_rating_clear
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.book_rating_close
import app.tfdn.lirelle.feature.book.resources.book_rating_error
import app.tfdn.lirelle.feature.book.resources.book_rating_title
import org.jetbrains.compose.resources.stringResource

internal const val BookRatingChipTag = "book-rating-chip"
internal const val BookRatingSheetTag = "book-rating-sheet"
internal const val BookRatingDialogTag = "book-rating-dialog"

private val DialogMaxWidth = 420.dp
private val DialogCorner = 28.dp

/**
 * Lets the reader set or clear their personal rating from the book page: a bottom sheet on phones and medium
 * screens, and a centred dialog on expanded (tablet landscape) screens. Stays open after saving so a second tap
 * on a star can pick a half star.
 */
@Composable
internal fun BookRatingModal(
    title: String,
    rating: Float?,
    halfStars: Boolean,
    saving: Boolean,
    error: Boolean,
    onRate: (Float?) -> Unit,
    onDismiss: () -> Unit,
) {
    if (LocalWindowWidthClass.current == WindowWidthClass.Expanded) {
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                modifier = Modifier
                    .widthIn(max = DialogMaxWidth)
                    .fillMaxWidth()
                    .testTag(BookRatingDialogTag),
                shape = RoundedCornerShape(DialogCorner),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                BookRatingContent(
                    title = title,
                    rating = rating,
                    halfStars = halfStars,
                    saving = saving,
                    error = error,
                    onRate = onRate,
                    onDismiss = onDismiss,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    } else {
        GripSheet(
            onDismissRequest = onDismiss,
            modifier = Modifier.testTag(BookRatingSheetTag),
        ) {
            BookRatingContent(
                title = title,
                rating = rating,
                halfStars = halfStars,
                saving = saving,
                error = error,
                onRate = onRate,
                onDismiss = onDismiss,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 20.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookRatingContent(
    title: String,
    rating: Float?,
    halfStars: Boolean,
    saving: Boolean,
    error: Boolean,
    onRate: (Float?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(Res.string.book_rating_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StarRatingInput(
            rating = rating,
            halfStars = halfStars,
            enabled = !saving,
            onRate = onRate,
            modifier = Modifier.fillMaxWidth(),
            showClear = false,
            centered = true,
        )
        if (error) {
            Text(
                text = stringResource(Res.string.book_rating_error),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (rating != null) {
                TextButton(
                    onClick = { onRate(null) },
                    enabled = !saving,
                    modifier = Modifier.testTag(StarRatingClearTag),
                ) {
                    WrappingLabel(stringResource(UiRes.string.star_rating_clear))
                }
            }
            Button(onClick = onDismiss) {
                WrappingLabel(stringResource(Res.string.book_rating_close))
            }
        }
    }
}
