package app.tfdn.lirelle.feature.player

import android.util.Log
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.downloads.R as DownloadsR
import app.tfdn.lirelle.core.downloads.formatsName
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.core.ui.fileSize
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

internal actual val supportsChromecast: Boolean = true

internal actual fun logPlayerWarn(tag: String, message: String, throwable: Throwable?) {
    if (throwable != null) {
        Log.w(tag, message, throwable)
    } else {
        Log.w(tag, message)
    }
}

@Composable
internal actual fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
internal actual fun formatSpeedNumber(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(speed, locale) {
        // Through its decimal text: 1.05f is 1.0499999 as a double.
        DecimalFormat("0.##", DecimalFormatSymbols.getInstance(locale)).format(BigDecimal(speed.toString()))
    }
}

@Composable
internal actual fun formatDeviceCopySummary(
    formats: Collection<DownloadFormat>,
    textName: TextName,
    bytes: Long,
): String {
    val resources = LocalResources.current
    return resources.getString(
        DownloadsR.string.downloads_formats_size,
        resources.formatsName(formats, textName),
        fileSize(bytes),
    )
}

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
    val slider = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    slider.value = value
    Slider(
        state = slider,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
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
