package app.tfdn.lirelle.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.core.ui.fileSize
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.autoupdatingCurrentLocale

internal actual val supportsChromecast: Boolean = false

internal actual fun logPlayerWarn(tag: String, message: String, throwable: Throwable?) = Unit

@Composable
internal actual fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@Composable
internal actual fun formatSpeedNumber(speed: Float): String = remember(speed) {
    val formatter = NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = NSLocale.autoupdatingCurrentLocale
        minimumFractionDigits = 0u
        maximumFractionDigits = 2u
    }
    formatter.stringFromNumber(NSNumber(float = speed)) ?: speed.toString()
}

@Composable
internal actual fun formatDeviceCopySummary(
    formats: Collection<DownloadFormat>,
    textName: TextName,
    bytes: Long,
): String {
    val size = fileSize(bytes)
    val names = formats.joinToString(", ") { format ->
        when (format) {
            DownloadFormat.Text -> when (textName) {
                TextName.Pdf -> "PDF"
                TextName.Cbz -> "CBZ"
                TextName.Cbr -> "CBR"
                TextName.Cb7 -> "CB7"
                TextName.Djvu -> "DjVu"
                TextName.Text -> "Text"
            }
            DownloadFormat.Audiobook -> "Audio"
            DownloadFormat.Narration -> "Narration"
        }
    }
    return "$names · $size"
}

@Composable
internal actual fun CastSheet(
    state: PlayerUiState,
    actions: CastActions,
    onDismiss: () -> Unit,
) = Unit

private val TrackHeight = 4.dp
private val ThumbSize = 16.dp
private const val DisabledAlpha = 0.38f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal actual fun SlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChangeFinished: (() -> Unit)?,
) {
    val interactions = remember { MutableInteractionSource() }
    val accent = MaterialTheme.colorScheme.primary
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interactions,
        thumb = {
            Box(
                Modifier
                    .size(ThumbSize)
                    .background(if (enabled) accent else accent.copy(alpha = DisabledAlpha), CircleShape),
            )
        },
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                modifier = Modifier.height(TrackHeight),
                enabled = enabled,
                drawStopIndicator = null,
                drawTick = { _, _ -> },
                thumbTrackGapSize = 0.dp,
                trackInsideCornerSize = 0.dp,
            )
        },
    )
}
