package app.tfdn.lirelle.feature.reader

import android.content.Context
import android.provider.Settings
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The highest value of the system's brightness setting. */
private const val SystemBrightnessMax = 255f

@Composable
internal actual fun ReaderWindowEffects(state: ReaderUiState, host: ReaderHostEvents, onLeave: () -> Unit) {
    BackHandler { if (!host.onBack()) onLeave() }
    val window = LocalActivity.current?.window ?: return
    KeepScreenOn(window)
    SystemBars(window, hidden = state.phase is ReaderPhase.Reading && !state.controlsShown, dark = state.colours.isDark)
    WindowBrightness(window, state.settings.brightness, host)
    VolumeKeys(window, state, host)
}

@Composable
private fun KeepScreenOn(window: Window) {
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/**
 * Hides the status and navigation bars while [hidden]; a swipe from an edge then shows them for a
 * moment. Their icons are dark on a light page and light on a [dark] one. On leaving, the bars
 * come back as they were.
 */
@Composable
private fun SystemBars(window: Window, hidden: Boolean, dark: Boolean) {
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
    DisposableEffect(controller, hidden, dark) {
        controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) controller.hide(WindowInsets.Type.systemBars()) else controller.show(WindowInsets.Type.systemBars())
        controller.setSystemBarsAppearance(if (dark) 0 else LightBars, LightBars)
        onDispose { }
    }
}

private const val LightBars =
    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS

/**
 * Gives the window the reader's [brightness], or the system's when it is null, and the one it had
 * before on leaving. Each time the reader comes to the front, [host] is told how bright the screen
 * is without the reader's own setting: where a first drag starts from.
 */
@Composable
private fun WindowBrightness(window: Window, brightness: Float?, host: ReaderHostEvents) {
    val before = remember(window) { window.attributes.screenBrightness }
    LifecycleResumeEffect(window, host) {
        systemBrightness(window.context, before)?.let(host::onSystemBrightness)
        onPauseOrDispose { }
    }
    DisposableEffect(window) {
        onDispose { window.setBrightness(before) }
    }
    DisposableEffect(window, brightness) {
        window.setBrightness(brightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        onDispose { }
    }
}

private fun Window.setBrightness(level: Float) {
    attributes = attributes.apply { screenBrightness = level }
}

/**
 * How bright the screen is when the reader does not say, from 0 to 1: what the window asked for
 * before the reader, or else the system's setting. Null when the device does not tell.
 */
private fun systemBrightness(context: Context, windowBrightness: Float): Float? {
    if (windowBrightness >= 0f) return windowBrightness.coerceAtMost(1f)
    val setting = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
    return if (setting < 0) null else (setting / SystemBrightnessMax).coerceIn(0f, 1f)
}

/**
 * Hears the volume keys before the window does, wherever the focus is, the web view included.
 * A key the reader takes is consumed, press and release, so that the volume does not change.
 */
@Composable
private fun VolumeKeys(window: Window, state: ReaderUiState, host: ReaderHostEvents) {
    val current by rememberUpdatedState(state)
    val currentHost by rememberUpdatedState(host)
    DisposableEffect(window) {
        val before = window.callback
        val keys = KeyInterceptor(before) { event -> onVolumeKey(event, current, currentHost) }
        window.callback = keys
        onDispose {
            // Something else may have wrapped the callback since: then this one stays, and lets everything through.
            keys.active = false
            if (window.callback === keys) window.callback = before
        }
    }
}

/** Whether [event] is a volume key the reader takes. A key held down turns one page only. */
private fun onVolumeKey(event: KeyEvent, state: ReaderUiState, host: ReaderHostEvents): Boolean {
    val volumeDown = when (event.keyCode) {
        KeyEvent.KEYCODE_VOLUME_DOWN -> true
        KeyEvent.KEYCODE_VOLUME_UP -> false
        else -> return false
    }
    val firstPress = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
    return if (firstPress) host.onVolumeKey(volumeDown) else state.takesVolumeKeys
}

/** The same rule as the view model's for a press: the option is on, the book is shown, nothing is above it. */
private val ReaderUiState.takesVolumeKeys: Boolean
    get() = settings.volumeKeys && opened && openSheet == null && endPanel == null && externalLink == null &&
        !noteOpen && highlightPanel == null && journalEditor == null && !tts.sheetOpen

/** A window's callback that offers each key to [onKey] first, and is otherwise [wrapped]. */
private class KeyInterceptor(
    private val wrapped: Window.Callback,
    private val onKey: (KeyEvent) -> Boolean,
) : Window.Callback by wrapped {
    var active = true

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (active && onKey(event)) || wrapped.dispatchKeyEvent(event)

    // The interface gives these two a body of its own, which delegation would leave in place.
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
        wrapped.onProvideKeyboardShortcuts(data, menu, deviceId)

    override fun onPointerCaptureChanged(hasCapture: Boolean) = wrapped.onPointerCaptureChanged(hasCapture)
}
