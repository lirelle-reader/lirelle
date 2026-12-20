@file:Suppress("TooManyFunctions")

package app.tfdn.lirelle.feature.comics

import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.util.Log
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import app.tfdn.lirelle.core.downloads.R as DownloadsR
import app.tfdn.lirelle.core.downloads.formatsName
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.core.ui.fileSize
import app.tfdn.lirelle.core.ui.rememberDayLabels
import java.text.NumberFormat
import kotlin.time.Instant

@Composable
internal actual fun ComicWindowEffects(barsOver: Boolean, darkGround: Boolean) {
    val window = LocalActivity.current?.window ?: return
    KeepScreenOn(window)
    SystemBars(window, hidden = !barsOver, darkGround)
}

@Composable
private fun KeepScreenOn(window: Window) {
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/**
 * Hides the status and navigation bars while [hidden]; a swipe from an edge then shows them for a moment.
 * Their icons are light over a [darkGround] and dark over a light one. On leaving, the bars come back as they
 * were.
 */
@Composable
private fun SystemBars(window: Window, hidden: Boolean, darkGround: Boolean) {
    val controller = window.insetsController ?: return
    DisposableEffect(controller) {
        val behaviour = controller.systemBarsBehavior
        val appearance = controller.systemBarsAppearance and LightBars
        onDispose {
            controller.show(WindowInsets.Type.systemBars())
            controller.systemBarsBehavior = behaviour
            controller.setSystemBarsAppearance(appearance, LightBars)
        }
    }
    // After the effect above, which remembers what the bars were before the reader changes them.
    DisposableEffect(controller, hidden, darkGround) {
        controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val bars = WindowInsets.Type.systemBars()
        if (hidden) controller.hide(bars) else controller.show(bars)
        controller.setSystemBarsAppearance(if (darkGround) 0 else LightBars, LightBars)
        onDispose {}
    }
}

private const val LightBars =
    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS

@Composable
internal actual fun isBuildDebuggable(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
}

@Composable
internal actual fun ComicsBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
internal actual fun systemAnimates(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

internal actual fun logPanelDebug(tag: String, message: String) {
    Log.d(tag, message)
}

@Composable
internal actual fun formatComicInt(value: Int): String =
    NumberFormat.getInstance(LocalConfiguration.current.locales[0]).format(value)

@Composable
internal actual fun formatComicDeviceCopySummary(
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

@Composable
internal actual fun rememberComicDayFormatter(): (at: Instant, now: Instant) -> String {
    val labels = rememberDayLabels()
    return remember(labels) { { at, now -> labels.of(at, now) } }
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
    val slider = remember(valueRange) { SliderState(value, trackRange = valueRange) }
    slider.value = value
    Slider(
        state = slider,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        thumb = thumb,
        track = track,
    )
}
