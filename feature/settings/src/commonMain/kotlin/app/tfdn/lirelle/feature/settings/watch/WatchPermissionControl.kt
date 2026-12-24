package app.tfdn.lirelle.feature.settings.watch

import androidx.compose.runtime.Composable

/**
 * Platform-specific Bluetooth permission prompt shown on Android when `BLUETOOTH_CONNECT` has not yet been
 * granted; no-op on iOS.
 */
@Composable
internal expect fun WatchBluetoothPermissionBanner(
    onPermissionGranted: () -> Unit,
)
