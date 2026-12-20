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
import app.tfdn.lirelle.feature.comics.resources.Res
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_audiobook
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_cb7
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_cbr
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_cbz
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_djvu
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_narration
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_pdf
import app.tfdn.lirelle.feature.comics.resources.comics_device_format_text
import app.tfdn.lirelle.feature.comics.resources.comics_device_formats_all
import app.tfdn.lirelle.feature.comics.resources.comics_device_formats_audiobook_narration
import app.tfdn.lirelle.feature.comics.resources.comics_device_formats_text_audiobook
import app.tfdn.lirelle.feature.comics.resources.comics_device_formats_text_narration
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleFile
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.autoupdatingCurrentLocale
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIApplication

private const val AppleEpochOffsetSeconds = 978_307_200L
private const val StatusBarHiddenNotification = "LirelleStatusBarHiddenChanged"

@Composable
internal actual fun ComicWindowEffects(barsOver: Boolean, darkGround: Boolean) {
    DisposableEffect(Unit) {
        val app = UIApplication.sharedApplication
        val previous = app.idleTimerDisabled
        app.idleTimerDisabled = true
        onDispose {
            app.idleTimerDisabled = previous
            NSNotificationCenter.defaultCenter.postNotificationName(
                aName = StatusBarHiddenNotification,
                `object` = null,
                userInfo = mapOf("hidden" to false),
            )
        }
    }
    DisposableEffect(barsOver) {
        NSNotificationCenter.defaultCenter.postNotificationName(
            aName = StatusBarHiddenNotification,
            `object` = null,
            userInfo = mapOf("hidden" to !barsOver),
        )
        onDispose {}
    }
}

@OptIn(ExperimentalNativeApi::class)
@Composable
internal actual fun isBuildDebuggable(): Boolean = Platform.isDebugBinary

@Composable
internal actual fun ComicsBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@Composable
internal actual fun systemAnimates(): Boolean = remember { !UIAccessibilityIsReduceMotionEnabled() }

internal actual fun logPanelDebug(tag: String, message: String) {
    println("$tag: $message")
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
): String {
    val size = remember(bytes) {
        NSByteCountFormatter.stringFromByteCount(bytes, countStyle = NSByteCountFormatterCountStyleFile)
    }
    val textLabel = stringResource(textNameRes(textName))
    val mask = (if (DownloadFormat.Text in formats) 1 else 0) or
        (if (DownloadFormat.Audiobook in formats) 2 else 0) or
        (if (DownloadFormat.Narration in formats) 4 else 0)
    val names = when (mask) {
        1 -> textLabel
        2 -> stringResource(Res.string.comics_device_format_audiobook)
        4 -> stringResource(Res.string.comics_device_format_narration)
        3 -> stringResource(Res.string.comics_device_formats_text_audiobook, textLabel)
        5 -> stringResource(Res.string.comics_device_formats_text_narration, textLabel)
        6 -> stringResource(Res.string.comics_device_formats_audiobook_narration)
        7 -> stringResource(Res.string.comics_device_formats_all, textLabel)
        else -> ""
    }
    return if (names.isEmpty()) size else "$names · $size"
}

private fun textNameRes(textName: TextName) = when (textName) {
    TextName.Text -> Res.string.comics_device_format_text
    TextName.Pdf -> Res.string.comics_device_format_pdf
    TextName.Cbz -> Res.string.comics_device_format_cbz
    TextName.Cbr -> Res.string.comics_device_format_cbr
    TextName.Cb7 -> Res.string.comics_device_format_cb7
    TextName.Djvu -> Res.string.comics_device_format_djvu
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
