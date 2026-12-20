package app.tfdn.lirelle.feature.settings

import androidx.compose.runtime.Composable

/** Intercepts the platform back gesture or button when [enabled]. No-op on platforms without a system back button. */
@Composable
internal expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)
