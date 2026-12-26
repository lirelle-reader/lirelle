@file:Suppress("TooManyFunctions")

package app.tfdn.lirelle.feature.reader

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.delay
import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleFile
import platform.Foundation.NSCalendar
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.autoupdatingCurrentLocale
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationSignificantTimeChangeNotification
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceBatteryLevelDidChangeNotification
import platform.UIKit.UIDeviceOrientation

internal actual val supportsVolumeKeys: Boolean = false

private const val ByteMask = 0xFF
private const val NibbleMask = 0x0F
private const val NibbleShift = 4
private const val HexRadix = 16
private const val AppleEpochOffsetSeconds = 978_307_200L
private const val ClockRefreshIntervalMs = 15_000L
private const val PercentScale = 100f
private const val PercentMax = 100

@Composable
internal actual fun formatLocaleInt(value: Int): String = remember(value) {
    val formatter = NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = NSLocale.autoupdatingCurrentLocale
        maximumFractionDigits = 0u
    }
    formatter.stringFromNumber(NSNumber(int = value)) ?: value.toString()
}

@Composable
internal actual fun formatLocaleFloat(value: Float): String = remember(value) {
    val formatter = NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = NSLocale.autoupdatingCurrentLocale
        maximumFractionDigits = 2u
    }
    formatter.stringFromNumber(NSNumber(float = value)) ?: value.toString()
}

@Composable
internal actual fun formatByteSize(bytes: Long): String = remember(bytes) {
    NSByteCountFormatter.stringFromByteCount(bytes, countStyle = NSByteCountFormatterCountStyleFile)
}

@Composable
internal actual fun formatSampleTime(hour: Int, minute: Int): String = remember(hour, minute) {
    val components = NSDateComponents().apply {
        this.hour = hour.toLong()
        this.minute = minute.toLong()
    }
    val date = NSCalendar.currentCalendar.dateFromComponents(components) ?: NSDate()
    val formatter = NSDateFormatter().apply {
        dateStyle = NSDateFormatterNoStyle
        timeStyle = NSDateFormatterShortStyle
        locale = NSLocale.autoupdatingCurrentLocale
    }
    formatter.stringFromDate(date)
}

@Composable
internal actual fun rememberTimeText(now: () -> Long): String? {
    val formatter = remember {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterNoStyle
            timeStyle = NSDateFormatterShortStyle
            locale = NSLocale.autoupdatingCurrentLocale
        }
    }
    var text by remember(formatter) { mutableStateOf(formatter.stringFromDate(NSDate())) }
    DisposableEffect(formatter) {
        val observer = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationSignificantTimeChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ ->
            text = formatter.stringFromDate(NSDate())
        }
        onDispose { NSNotificationCenter.defaultCenter.removeObserver(observer) }
    }
    LaunchedEffect(formatter) {
        while (true) {
            delay(ClockRefreshIntervalMs)
            text = formatter.stringFromDate(NSDate())
        }
    }
    return text
}

@Composable
internal actual fun rememberBatteryPercent(): Int? {
    var percent by remember { mutableStateOf(currentBatteryPercent()) }
    DisposableEffect(Unit) {
        val device = UIDevice.currentDevice
        val wasEnabled = device.batteryMonitoringEnabled
        device.batteryMonitoringEnabled = true
        percent = currentBatteryPercent()
        val observer = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIDeviceBatteryLevelDidChangeNotification,
            `object` = device,
            queue = NSOperationQueue.mainQueue,
        ) { _ ->
            percent = currentBatteryPercent()
        }
        onDispose {
            NSNotificationCenter.defaultCenter.removeObserver(observer)
            device.batteryMonitoringEnabled = wasEnabled
        }
    }
    return percent
}

private fun currentBatteryPercent(): Int? {
    val level = UIDevice.currentDevice.batteryLevel
    if (level < 0f) return null
    return (level * PercentScale).roundToInt().coerceIn(0, PercentMax)
}

@Composable
internal actual fun ReaderBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@OptIn(ExperimentalForeignApi::class)
internal actual fun secureRandomHex(byteCount: Int): String {
    val bytes = ByteArray(byteCount)
    if (byteCount > 0) {
        bytes.usePinned { pinned ->
            SecRandomCopyBytes(kSecRandomDefault, byteCount.toULong(), pinned.addressOf(0))
        }
    }
    return bytes.joinToString("") { byte ->
        val v = byte.toInt() and ByteMask
        val hi = (v ushr NibbleShift).toString(HexRadix)
        val lo = (v and NibbleMask).toString(HexRadix)
        "$hi$lo"
    }
}

internal actual fun constantTimeEquals(a: String, b: String): Boolean {
    val aBytes = a.encodeToByteArray()
    val bBytes = b.encodeToByteArray()
    if (aBytes.size != bBytes.size) return false
    var diff = 0
    for (i in aBytes.indices) {
        diff = diff or (aBytes[i].toInt() xor bBytes[i].toInt())
    }
    return diff == 0
}

@Composable
internal actual fun rememberOpenExternalUrl(): (String) -> Unit = remember {
    { url ->
        NSURL.URLWithString(url)?.let { parsed ->
            UIApplication.sharedApplication.openURL(parsed, emptyMap<Any?, Any?>(), null)
        }
    }
}

@Composable
internal actual fun isLandscapeOrientation(): Boolean {
    val orientation = UIDevice.currentDevice.orientation
    return orientation == UIDeviceOrientation.UIDeviceOrientationLandscapeLeft ||
        orientation == UIDeviceOrientation.UIDeviceOrientationLandscapeRight
}

@Composable
internal actual fun rememberDayFormatter(): (at: Instant, now: Instant) -> String {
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

@Composable
internal actual fun formatDeviceCopySummary(
    formats: Collection<DownloadFormat>,
    textName: TextName,
    bytes: Long,
): String {
    val size = formatByteSize(bytes)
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
    return "$names · $size"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal actual fun rememberSliderState(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): SliderState = remember(valueRange) { SliderState(value, valueRange = valueRange) }

@Composable
internal actual fun readerPageInsets(): WindowInsets = WindowInsets.safeDrawing

@Composable
internal actual fun systemAnimates(): Boolean {
    var animates by remember { mutableStateOf(!UIAccessibilityIsReduceMotionEnabled()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val refresh: (platform.Foundation.NSNotification?) -> Unit = {
            animates = !UIAccessibilityIsReduceMotionEnabled()
        }
        val motionObserver = center.addObserverForName(
            name = UIAccessibilityReduceMotionStatusDidChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
            usingBlock = refresh,
        )
        val activeObserver = center.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
            usingBlock = refresh,
        )
        onDispose {
            center.removeObserver(motionObserver)
            center.removeObserver(activeObserver)
        }
    }
    return animates
}

internal actual fun logReaderDebug(tag: String, message: String) {
    println("[$tag] $message")
}
