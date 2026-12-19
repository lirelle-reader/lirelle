package app.tfdn.lirelle.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.ui.resources.Res as UiRes
import app.tfdn.lirelle.core.ui.resources.progress_percent
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

internal const val BrightnessIndicatorTag = "reader-brightness"
private val IndicatorUprightPadding = 4.dp
private val IndicatorIconSize = 14.dp
private val IndicatorBarHeight = 3.dp
private const val IndicatorInkAlpha = 0.7f
private const val IndicatorTrackAlpha = 0.25f
private const val Hundred = 100
private val IndicatorBarWidth = 96.dp

/**
 * What the reader does to its window while it is shown, all of it undone when it is left: the
 * screen stays on, the system bars are hidden while reading and shown with the controls, the
 * brightness is the reader's, the volume keys turn the pages when the option is on, and the
 * system's back goes through the reader before leaving it.
 *
 * @param onLeave back was pressed and the reader had nothing left to close.
 */
@Composable
internal expect fun ReaderWindowEffects(state: ReaderUiState, host: ReaderHostEvents, onLeave: () -> Unit)

/**
 * The brightness level as a quiet bar while the edge is being dragged, placed in the empty
 * band above the text, where it hides none of it.
 */
@Composable
internal fun BrightnessIndicator(level: Float, modifier: Modifier = Modifier) {
    val shown = level.coerceIn(0f, 1f)
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        modifier = modifier
            .testTag(BrightnessIndicatorTag)
            .padding(horizontal = 16.dp, vertical = IndicatorUprightPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.BrightnessMedium,
            contentDescription = null,
            modifier = Modifier.size(IndicatorIconSize),
            tint = ink.copy(alpha = IndicatorInkAlpha),
        )
        Box(
            Modifier
                .width(IndicatorBarWidth)
                .height(IndicatorBarHeight)
                .background(ink.copy(alpha = IndicatorTrackAlpha), CircleShape),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(shown)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
        Text(
            text = stringResource(UiRes.string.progress_percent, (shown * Hundred).roundToInt()),
            style = MaterialTheme.typography.labelSmall,
            color = ink.copy(alpha = IndicatorInkAlpha),
            maxLines = 1,
            softWrap = false,
        )
    }
}
