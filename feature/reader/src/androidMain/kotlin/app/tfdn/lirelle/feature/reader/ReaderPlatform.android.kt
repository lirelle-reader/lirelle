@file:Suppress("TooManyFunctions")

package app.tfdn.lirelle.feature.reader

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.tfdn.lirelle.core.downloads.R as DownloadsR
import app.tfdn.lirelle.core.downloads.formatsName
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.core.ui.fileSize
import app.tfdn.lirelle.core.ui.rememberDayLabels
import kotlin.time.Instant
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.NumberFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import kotlinx.coroutines.delay

internal actual val supportsVolumeKeys: Boolean = true

private val SharedRandom = SecureRandom()

@Composable
internal actual fun formatLocaleInt(value: Int): String =
    NumberFormat.getInstance(LocalConfiguration.current.locales[0]).format(value)

@Composable
internal actual fun formatLocaleFloat(value: Float): String =
    NumberFormat.getInstance(LocalConfiguration.current.locales[0]).format(value)

@Composable
internal actual fun formatByteSize(bytes: Long): String =
    Formatter.formatFileSize(LocalContext.current, bytes)

@Composable
internal actual fun formatSampleTime(hour: Int, minute: Int): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(LocalConfiguration.current.locales[0])
        .format(LocalTime.of(hour, minute))

private const val MillisPerMinute = 60_000L
private const val Hundred = 100

internal fun timeText(context: Context, millis: Long): String = DateFormat.getTimeFormat(context).format(Date(millis))

@Composable
internal actual fun rememberTimeText(now: () -> Long): String? {
    val context = LocalContext.current
    val currentNow by rememberUpdatedState(now)
    var text by remember { mutableStateOf(timeText(context, now())) }
    LaunchedEffect(context) {
        while (true) {
            text = timeText(context, currentNow())
            delay(MillisPerMinute - currentNow() % MillisPerMinute)
        }
    }
    return text
}

@Composable
internal actual fun rememberBatteryPercent(): Int? {
    val context = LocalContext.current
    var percent by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                percent = batteryPercentOf(intent)
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val last = ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        percent = batteryPercentOf(last)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return percent
}

private fun batteryPercentOf(intent: Intent?): Int? {
    if (intent == null) return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    return (level * Hundred / scale).coerceIn(0, Hundred)
}

@Composable
internal actual fun ReaderBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

internal actual fun secureRandomHex(byteCount: Int): String =
    ByteArray(byteCount).also(SharedRandom::nextBytes).joinToString("") { "%02x".format(it) }

internal actual fun constantTimeEquals(a: String, b: String): Boolean =
    MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

internal fun Context.openInBrowser(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.reader_no_browser, Toast.LENGTH_LONG).show()
    }
}

@Composable
internal actual fun rememberOpenExternalUrl(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) { { url -> context.openInBrowser(url) } }
}

@Composable
internal actual fun isLandscapeOrientation(): Boolean =
    LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

@Composable
internal actual fun rememberDayFormatter(): (at: Instant, now: Instant) -> String {
    val labels = rememberDayLabels()
    return remember(labels) { { at, now -> labels.of(at, now) } }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal actual fun rememberSliderState(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): SliderState = remember(valueRange) { SliderState(value, trackRange = valueRange) }

@Composable
internal actual fun readerPageInsets(): WindowInsets = WindowInsets.displayCutout

@Composable
internal actual fun systemAnimates(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var animates by remember(resolver) {
        mutableStateOf(
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f,
        )
    }
    DisposableEffect(resolver, lifecycle) {
        fun refresh() {
            animates = Settings.Global.getFloat(
                resolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) != 0f
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        if (uri != null) resolver.registerContentObserver(uri, false, observer)
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycle.addObserver(lifecycleObserver)
        onDispose {
            resolver.unregisterContentObserver(observer)
            lifecycle.removeObserver(lifecycleObserver)
        }
    }
    return animates
}

internal actual fun logReaderDebug(tag: String, message: String) {
    if (android.util.Log.isLoggable(tag, android.util.Log.DEBUG)) android.util.Log.d(tag, message)
}
