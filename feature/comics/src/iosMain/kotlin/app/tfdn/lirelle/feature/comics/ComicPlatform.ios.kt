package app.tfdn.lirelle.feature.comics

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import kotlin.time.Instant
import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleFile
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSLog
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.autoupdatingCurrentLocale
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIApplication

private const val AppleEpochOffsetSeconds = 978_307_200L

@Composable
internal actual fun ComicWindowEffects(barsOver: Boolean, darkGround: Boolean) {
    DisposableEffect(Unit) {
        val app = UIApplication.sharedApplication
        val previous = app.idleTimerDisabled
        app.idleTimerDisabled = true
        onDispose { app.idleTimerDisabled = previous }
    }
}

@Composable
internal actual fun isBuildDebuggable(): Boolean = false

@Composable
internal actual fun ComicsBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@Composable
internal actual fun systemAnimates(): Boolean = remember { !UIAccessibilityIsReduceMotionEnabled() }

internal actual fun logPanelDebug(tag: String, message: String) {
    NSLog("%@: %@", tag, message)
}

@Composable
internal actual fun formatComicInt(value: Int): String = remember(value) {
    val formatter = NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = NSLocale.autoupdatingCurrentLocale
        maximumFractionDigits = 0u
    }
    formatter.stringFromNumber(NSNumber(int = value)) ?: value.toString()
}

@Composable
internal actual fun formatComicDeviceCopySummary(
    formats: Collection<DownloadFormat>,
    textName: TextName,
    bytes: Long,
): String = remember(formats, textName, bytes) {
    val size = NSByteCountFormatter.stringFromByteCount(bytes, countStyle = NSByteCountFormatterCountStyleFile)
    val names = formats.joinToString(", ") { format ->
        when (format) {
            DownloadFormat.Text -> when (textName) {
                TextName.Pdf -> "PDF"
                TextName.Cbz -> "CBZ"
                TextName.Djvu -> "DjVu"
                else -> "Text"
            }
            DownloadFormat.Audiobook -> "Audio"
            DownloadFormat.Narration -> "Narration"
        }
    }
    "$names · $size"
}

@Composable
internal actual fun rememberComicDayFormatter(): (at: Instant, now: Instant) -> String {
    val formatter = remember {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterMediumStyle
            timeStyle = NSDateFormatterNoStyle
            doesRelativeDateFormatting = true
            locale = NSLocale.autoupdatingCurrentLocale
        }
    }
    return remember(formatter) {
        { at, _ ->
            val date = NSDate(
                timeIntervalSinceReferenceDate = (at.epochSeconds - AppleEpochOffsetSeconds).toDouble(),
            )
            formatter.stringFromDate(date)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal actual fun ComicPlatformSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier,
    enabled: Boolean,
    onValueChangeFinished: () -> Unit,
    thumb: @Composable (SliderState) -> Unit,
    track: @Composable (SliderState) -> Unit,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        thumb = thumb,
        track = track,
    )
}
