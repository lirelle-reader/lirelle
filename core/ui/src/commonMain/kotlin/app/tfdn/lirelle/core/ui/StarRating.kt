package app.tfdn.lirelle.core.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.MaxStarRating
import app.tfdn.lirelle.core.library.model.formatRating
import app.tfdn.lirelle.core.library.model.nextStarRating
import app.tfdn.lirelle.core.library.model.ratingFromFraction
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.star_rating_clear
import app.tfdn.lirelle.core.ui.resources.star_rating_clear_action
import app.tfdn.lirelle.core.ui.resources.star_rating_description
import app.tfdn.lirelle.core.ui.resources.star_rating_half_hint
import app.tfdn.lirelle.core.ui.resources.star_rating_rate_action
import app.tfdn.lirelle.core.ui.resources.star_rating_unrated
import app.tfdn.lirelle.core.ui.resources.star_rating_value
import app.tfdn.lirelle.core.ui.resources.star_rating_whole_hint
import org.jetbrains.compose.resources.stringResource

const val StarRatingRowTag = "star-rating-row"
const val StarRatingValueTag = "star-rating-value"
const val StarRatingClearTag = "star-rating-clear"

fun starRatingStarTag(star: Int): String = "star-rating-star-$star"

private const val HalfStep = 0.5f
private val DefaultDisplayStarSize = 14.dp
private val DefaultInputStarSize = 32.dp
private val DefaultInputTouchTarget = 48.dp

/** Read-only row of five stars supporting whole and half stars, with a single merged TalkBack description. */
@Composable
fun StarRatingDisplay(
    rating: Float,
    modifier: Modifier = Modifier,
    starSize: Dp = DefaultDisplayStarSize,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val localeTag = currentLocaleTag()
    val formatted = remember(rating, localeTag) { formatRating(rating, localeTag) }
    val description = stringResource(Res.string.star_rating_description, formatted)
    Row(modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        for (star in 1..MaxStarRating) {
            Icon(
                imageVector = starIconFor(rating, star),
                contentDescription = null,
                modifier = Modifier.size(starSize),
                tint = tint,
            )
        }
    }
}

/**
 * Interactive five-star rating control shared across the book page, reading history, and end panels.
 *
 * Every star keeps a full [touchTarget] (48 dp by default). When [halfStars] is true, tapping star `n` cycles
 * `n → n − 0.5 → null`, and dragging horizontally across the row scrubs continuously in `0.5` steps before
 * committing on release. Without [halfStars], tapping star `n` toggles `n` / `null` and dragging snaps to whole
 * stars (`1..5`).
 */
@Composable
fun StarRatingInput(
    rating: Float?,
    halfStars: Boolean,
    enabled: Boolean,
    onRate: (Float?) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = DefaultInputStarSize,
    touchTarget: Dp = DefaultInputTouchTarget,
    showValue: Boolean = true,
    showClear: Boolean = true,
    showHint: Boolean = true,
    centered: Boolean = false,
) {
    val localeTag = currentLocaleTag()
    var dragPreview by remember { mutableStateOf<Float?>(null) }
    val shown = dragPreview ?: rating
    val alignment = if (centered) Alignment.CenterHorizontally else Alignment.Start

    Column(
        modifier = modifier,
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showValue || (showClear && rating != null)) {
            StarRatingHeader(
                shown = shown,
                hasRating = rating != null,
                localeTag = localeTag,
                enabled = enabled,
                showValue = showValue,
                showClear = showClear,
                centered = centered,
                onClear = { onRate(null) },
            )
        }
        StarRatingRow(
            rating = rating,
            shown = shown,
            halfStars = halfStars,
            enabled = enabled,
            localeTag = localeTag,
            starSize = starSize,
            touchTarget = touchTarget,
            onDragPreview = { dragPreview = it },
            onRate = onRate,
        )
        if (showHint) {
            val hint = if (halfStars) Res.string.star_rating_half_hint else Res.string.star_rating_whole_hint
            Text(
                text = stringResource(hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarRatingHeader(
    shown: Float?,
    hasRating: Boolean,
    localeTag: String,
    enabled: Boolean,
    showValue: Boolean,
    showClear: Boolean,
    centered: Boolean,
    onClear: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(
            12.dp,
            if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (showValue) {
            val valueText = shown?.let {
                stringResource(Res.string.star_rating_value, formatRating(it, localeTag))
            } ?: stringResource(Res.string.star_rating_unrated)
            Text(
                text = valueText,
                modifier = Modifier.testTag(StarRatingValueTag),
                style = MaterialTheme.typography.labelLarge,
                color = if (shown != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (showClear && hasRating) {
            TextButton(
                onClick = onClear,
                enabled = enabled,
                modifier = Modifier.testTag(StarRatingClearTag),
            ) {
                WrappingLabel(stringResource(Res.string.star_rating_clear))
            }
        }
    }
}

@Composable
private fun StarRatingRow(
    rating: Float?,
    shown: Float?,
    halfStars: Boolean,
    enabled: Boolean,
    localeTag: String,
    starSize: Dp,
    touchTarget: Dp,
    onDragPreview: (Float?) -> Unit,
    onRate: (Float?) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentRating by rememberUpdatedState(rating)
    val currentOnRate by rememberUpdatedState(onRate)
    var rowWidthPx by remember { mutableIntStateOf(0) }
    var lastPreview by remember { mutableStateOf<Float?>(null) }
    Row(
        modifier = Modifier
            .testTag(StarRatingRowTag)
            .onSizeChanged { rowWidthPx = it.width }
            .pointerInput(enabled, halfStars, rtl) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val next = dragValueAt(offset.x, rowWidthPx, rtl, halfStars)
                            ?: return@detectHorizontalDragGestures
                        lastPreview = next
                        onDragPreview(next)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onHorizontalDrag = { change, _ ->
                        val next = dragValueAt(change.position.x, rowWidthPx, rtl, halfStars)
                            ?: return@detectHorizontalDragGestures
                        change.consume()
                        if (next != lastPreview) {
                            lastPreview = next
                            onDragPreview(next)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragEnd = {
                        val committed = lastPreview
                        lastPreview = null
                        onDragPreview(null)
                        if (committed != null && committed != currentRating) currentOnRate(committed)
                    },
                    onDragCancel = {
                        lastPreview = null
                        onDragPreview(null)
                    },
                )
            },
    ) {
        for (star in 1..MaxStarRating) {
            StarButton(
                star = star,
                rating = rating,
                shown = shown,
                halfStars = halfStars,
                enabled = enabled,
                localeTag = localeTag,
                starSize = starSize,
                touchTarget = touchTarget,
                onRate = onRate,
            )
        }
    }
}

@Composable
private fun StarButton(
    star: Int,
    rating: Float?,
    shown: Float?,
    halfStars: Boolean,
    enabled: Boolean,
    localeTag: String,
    starSize: Dp,
    touchTarget: Dp,
    onRate: (Float?) -> Unit,
) {
    val target = nextStarRating(rating, star, halfStars)
    val holdsCurrent = shown != null &&
        (shown == star.toFloat() || (halfStars && shown == star - HalfStep))
    val filled = shown != null && shown >= star - HalfStep
    val actionDescription = target?.let {
        stringResource(Res.string.star_rating_rate_action, formatRating(it, localeTag))
    } ?: stringResource(Res.string.star_rating_clear_action)
    IconButton(
        onClick = { onRate(target) },
        modifier = Modifier
            .size(touchTarget)
            .testTag(starRatingStarTag(star))
            .semantics { selected = holdsCurrent },
        enabled = enabled,
    ) {
        Icon(
            imageVector = starIconFor(shown, star),
            contentDescription = actionDescription,
            modifier = Modifier.size(starSize),
            tint = if (filled && enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
}

private fun dragValueAt(x: Float, widthPx: Int, rtl: Boolean, halfStars: Boolean): Float? {
    if (widthPx <= 0) return null
    val raw = (x / widthPx.toFloat()).coerceIn(0f, 1f)
    val fraction = if (rtl) 1f - raw else raw
    return ratingFromFraction(fraction, halfStars)
}

private fun starIconFor(rating: Float?, star: Int): ImageVector = when {
    rating == null -> Icons.Rounded.StarBorder
    rating >= star.toFloat() -> Icons.Rounded.Star
    rating >= star - HalfStep -> Icons.AutoMirrored.Rounded.StarHalf
    else -> Icons.Rounded.StarBorder
}

@Composable
internal expect fun currentLocaleTag(): String
