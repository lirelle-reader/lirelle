package app.tfdn.lirelle.feature.settings

import androidx.compose.runtime.Composable

@Composable
internal actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // iOS has no system back button; navigation bars provide explicit back/close controls.
}
