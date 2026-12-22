package app.tfdn.lirelle.feature.player

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.TextName
import app.tfdn.lirelle.feature.player.controller.PlayerUiState

internal expect fun logPlayerWarn(tag: String, message: String, throwable: Throwable? = null)

internal expect val supportsChromecast: Boolean

@Composable
internal expect fun PlayerBackHandler(enabled: Boolean = true, onBack: () -> Unit)

@Composable
internal expect fun formatSpeedNumber(speed: Float): String

@Composable
internal expect fun formatDeviceCopySummary(
    formats: Collection<DownloadFormat>,
    textName: TextName,
    bytes: Long,
): String

@Composable
internal expect fun CastSheet(
    state: PlayerUiState,
    actions: CastActions,
    onDismiss: () -> Unit,
)

@Composable
internal expect fun SlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
)
