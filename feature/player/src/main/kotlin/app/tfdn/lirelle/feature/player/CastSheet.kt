package app.tfdn.lirelle.feature.player

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.feature.player.controller.PlayerUiState
import app.tfdn.lirelle.feature.player.service.CastDeviceSummary
import app.tfdn.lirelle.feature.player.service.CastSessionExtras
import kotlin.math.roundToInt

internal const val CastSheetTag = "player-cast-sheet"
internal const val CastStopButtonTag = "player-cast-stop"
internal const val CastSwitchButtonTag = "player-cast-switch"
internal const val CastVolumeSliderTag = "player-cast-volume"

private const val ApiLocalNetwork = 37
private const val PermissionLocalNetwork = "android.permission.ACCESS_LOCAL_NETWORK"
private val DeviceListMaxHeight = 360.dp
private val DeviceIconContainerSize = 40.dp
private val DeviceRowCorner = 12.dp
private const val PercentScale = 100

/**
 * Sheet for picking a Chromecast receiver or controlling the active Cast session (volume, mute, switch device,
 * stop casting). Discovery runs only while this sheet is open and local network access is granted.
 */
@Composable
internal actual fun CastSheet(
    state: PlayerUiState,
    actions: CastActions,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val requiresPermission = Build.VERSION.SDK_INT >= ApiLocalNetwork
    var hasLocalNetwork by remember {
        mutableStateOf(
            !requiresPermission ||
                ContextCompat.checkSelfPermission(context, PermissionLocalNetwork) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasLocalNetwork = granted
    }
    LaunchedEffect(requiresPermission, hasLocalNetwork) {
        if (requiresPermission && !hasLocalNetwork) {
            permissionLauncher.launch(PermissionLocalNetwork)
        }
    }
    DisposableEffect(hasLocalNetwork) {
        if (hasLocalNetwork) actions.startCastDiscovery()
        onDispose { if (hasLocalNetwork) actions.stopCastDiscovery() }
    }
    var switching by rememberSaveable { mutableStateOf(false) }
    val cast = state.cast
    PanelSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .testTag(CastSheetTag),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                !hasLocalNetwork -> CastPermissionContent {
                    permissionLauncher.launch(PermissionLocalNetwork)
                }
                cast.isConnected && !switching -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ConnectedCastContent(
                        state = state,
                        cast = cast,
                        actions = actions,
                        onSwitch = { switching = true },
                        onStop = {
                            actions.disconnectCast()
                            onDismiss()
                        },
                    )
                }
                else -> CastPickerContent(
                    cast = cast,
                    canGoBack = cast.isConnected && switching,
                    onBack = { switching = false },
                    onPick = { device ->
                        switching = false
                        actions.connectCast(device.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun CastPermissionContent(onGrant: () -> Unit) {
    Text(
        text = stringResource(R.string.player_cast_sheet_title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text = stringResource(R.string.player_cast_permission_needed),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = onGrant, modifier = Modifier.fillMaxWidth()) {
        SingleLineLabel(stringResource(R.string.player_cast_permission_grant))
    }
}

@Composable
private fun CastPickerContent(
    cast: CastSessionExtras,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onPick: (CastDeviceSummary) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (canGoBack) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.player_cast_back),
                )
            }
        }
        Text(
            text = stringResource(R.string.player_cast_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (cast.discovering) {
            Text(
                text = stringResource(R.string.player_cast_searching),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (cast.devices.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.player_cast_empty),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.player_cast_wifi_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = DeviceListMaxHeight),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(cast.devices, key = { it.id }) { device ->
                CastDeviceRow(
                    device = device,
                    connecting = cast.isConnecting && cast.deviceId == device.id,
                    connected = cast.isConnected && cast.deviceId == device.id,
                    onClick = { onPick(device) },
                )
            }
        }
    }
}

@Composable
private fun CastDeviceRow(
    device: CastDeviceSummary,
    connecting: Boolean,
    connected: Boolean,
    onClick: () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DeviceRowCorner))
            .background(if (connected) colours.primaryContainer else colours.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(DeviceIconContainerSize)
                .clip(CircleShape)
                .background(colours.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = deviceIcon(device),
                contentDescription = null,
                tint = colours.primary,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.friendlyName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (device.modelName.isNotBlank()) {
                Text(
                    text = device.modelName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colours.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (connecting) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else if (connected) {
            Icon(
                imageVector = Icons.Rounded.CastConnected,
                contentDescription = null,
                tint = colours.primary,
            )
        }
    }
}

@Composable
private fun ConnectedCastContent(
    state: PlayerUiState,
    cast: CastSessionExtras,
    actions: CastActions,
    onSwitch: () -> Unit,
    onStop: () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val otherDevices = cast.devices.count { it.id != cast.deviceId }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(DeviceIconContainerSize)
                .clip(CircleShape)
                .background(colours.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CastConnected,
                contentDescription = null,
                tint = colours.onPrimary,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cast.deviceName.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.title.isNotEmpty()) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = colours.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DeviceRowCorner))
            .background(colours.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.player_cast_volume),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = stringResource(R.string.player_cast_volume_percent, (cast.volume * PercentScale).roundToInt()),
                style = MaterialTheme.typography.labelMedium,
                color = colours.primary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = { actions.setCastVolume(muted = !cast.muted) }) {
                Icon(
                    imageVector = if (cast.muted) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = stringResource(
                        if (cast.muted) R.string.player_cast_unmute else R.string.player_cast_mute,
                    ),
                )
            }
            Slider(
                value = if (cast.muted) 0f else cast.volume,
                onValueChange = { level -> actions.setCastVolume(volume = level, muted = false) },
                modifier = Modifier
                    .weight(1f)
                    .testTag(CastVolumeSliderTag),
            )
        }
    }

    if (otherDevices > 0) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(DeviceRowCorner))
                .background(colours.surfaceContainerHigh)
                .clickable(role = Role.Button, onClick = onSwitch)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag(CastSwitchButtonTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = colours.primary)
            Text(
                text = stringResource(R.string.player_cast_switch_device, otherDevices),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    OutlinedButton(
        onClick = onStop,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(CastStopButtonTag),
    ) {
        SingleLineLabel(stringResource(R.string.player_cast_stop))
    }
}

private fun deviceIcon(device: CastDeviceSummary): ImageVector = when {
    device.isAudioGroup -> Icons.Rounded.SpeakerGroup
    device.hasVideo -> Icons.Rounded.Tv
    else -> Icons.Rounded.Speaker
}
