package app.tfdn.lirelle.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import platform.UIKit.UIApplication
import platform.UIKit.UIScreen

@Composable
internal actual fun ReaderWindowEffects(state: ReaderUiState, host: ReaderHostEvents, onLeave: () -> Unit) {
    DisposableEffect(Unit) {
        val app = UIApplication.sharedApplication
        val wasDisabled = app.idleTimerDisabled
        app.idleTimerDisabled = true
        onDispose { app.idleTimerDisabled = wasDisabled }
    }
    val screen = UIScreen.mainScreen
    val before = remember { screen.brightness.toFloat() }
    LaunchedEffect(Unit) {
        host.onSystemBrightness(before.coerceIn(0f, 1f))
    }
    DisposableEffect(Unit) {
        onDispose { screen.brightness = before.toDouble() }
    }
    LaunchedEffect(state.settings.brightness) {
        val target = state.settings.brightness ?: before
        screen.brightness = target.coerceIn(0f, 1f).toDouble()
    }
}
