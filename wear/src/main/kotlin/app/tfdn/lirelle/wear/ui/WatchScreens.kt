package app.tfdn.lirelle.wear.ui

import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.tfdn.lirelle.core.watch.WatchChapter
import app.tfdn.lirelle.core.watch.WatchStoredBook
import app.tfdn.lirelle.core.watch.WatchTransferState
import app.tfdn.lirelle.wear.R
import app.tfdn.lirelle.wear.playback.WatchPlayerUiState
import app.tfdn.lirelle.wear.playback.WatchSleepTimer
import kotlin.math.roundToInt

private const val PercentScale = 100
private const val MillisPerMinute = 60_000L
private val SpeedOptions = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
private val SleepMinuteOptions = listOf(5, 10, 15, 30, 45, 60)

@Composable
fun WatchLibraryScreen(
    books: List<WatchStoredBook>,
    transfers: List<WatchTransferState>,
    nowPlayingTitle: String?,
    needsBluetoothPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenBook: (WatchStoredBook) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader {
                    Text(
                        text = stringResource(R.string.wear_library_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            if (needsBluetoothPermission) {
                item {
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.wear_bt_permission_needed), maxLines = 1)
                    }
                }
            }
            if (nowPlayingTitle != null) {
                item {
                    FilledTonalButton(onClick = onOpenNowPlaying, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.wear_now_playing, nowPlayingTitle),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            items(transfers, key = { it.transferId }) { transfer ->
                val pct = if (transfer.totalBytes > 0L) {
                    ((transfer.bytesReceived * PercentScale) / transfer.totalBytes).toInt().coerceIn(0, PercentScale)
                } else {
                    0
                }
                Card(onClick = { onCancelTransfer(transfer.transferId) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = transfer.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.wear_transfer_downloading, pct),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.wear_cancel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (books.isEmpty() && transfers.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.wear_library_empty),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            } else {
                items(books, key = { "${it.profileId}:${it.bookId}" }) { book ->
                    val pct = if (book.durationMs > 0L) {
                        ((book.positionMs * PercentScale) / book.durationMs).toInt().coerceIn(0, PercentScale)
                    } else {
                        0
                    }
                    Card(onClick = { onOpenBook(book) }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.wear_book_progress, pct),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    FilledIconButton(onClick = onSyncNow) {
                        Icon(Icons.Rounded.Sync, contentDescription = stringResource(R.string.wear_sync_now))
                    }
                    FilledIconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.wear_settings_title))
                    }
                }
            }
        }
    }
}

@Composable
fun WatchPlayerScreen(
    state: WatchPlayerUiState,
    onTogglePlayPause: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onOpenChapters: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenSleep: () -> Unit,
) {
    val context = LocalContext.current
    val manifest = state.manifest
    ScreenScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 28.dp, bottom = 16.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = manifest?.title.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = state.currentChapter?.title.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalIconButton(
                    onClick = onSkipBack,
                    modifier = Modifier.size(44.dp),
                ) {
                    Text(
                        text = stringResource(R.string.wear_player_skip_back, manifest?.skipBackSeconds ?: 15),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (state.isPlaying) R.string.wear_player_pause else R.string.wear_player_play,
                        ),
                    )
                }
                FilledTonalIconButton(
                    onClick = onSkipForward,
                    modifier = Modifier.size(44.dp),
                ) {
                    Text(
                        text = stringResource(R.string.wear_player_skip_forward, manifest?.skipForwardSeconds ?: 30),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onOpenChapters,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                        contentDescription = stringResource(R.string.wear_player_chapters),
                        modifier = Modifier.size(18.dp),
                    )
                }
                FilledTonalIconButton(
                    onClick = onCycleSpeed,
                    modifier = Modifier.size(36.dp),
                ) {
                    val formatted = formatSpeed(state.playbackSpeed)
                    Text(
                        text = stringResource(R.string.wear_player_speed, formatted),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
                FilledTonalIconButton(
                    onClick = onOpenSleep,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = sleepShortLabel(state.sleepTimer),
                        tint = if (state.sleepTimer !is WatchSleepTimer.Off) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
                FilledTonalIconButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.BluetoothAudio,
                        contentDescription = stringResource(R.string.wear_player_audio_output),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun WatchChaptersScreen(
    chapters: List<WatchChapter>,
    currentIndex: Int,
    onSelectChapter: (Int) -> Unit,
) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = currentIndex.coerceAtLeast(0))
    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                ListHeader {
                    Text(
                        text = stringResource(R.string.wear_player_chapters),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            itemsIndexed(chapters) { index, chapter ->
                val isCurrent = index == currentIndex
                val durationMin = ((chapter.endMs - chapter.startMs).coerceAtLeast(0L) / MillisPerMinute).toInt()
                Card(onClick = { onSelectChapter(index) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (durationMin > 0) {
                        Text(
                            text = stringResource(R.string.wear_player_sleep_minutes, durationMin),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WatchSleepTimerScreen(
    current: WatchSleepTimer,
    onSelect: (WatchSleepTimer) -> Unit,
) {
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                ListHeader {
                    Text(
                        text = stringResource(R.string.wear_player_sleep),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            item {
                FilledTonalButton(onClick = { onSelect(WatchSleepTimer.Off) }, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(R.string.wear_player_sleep_off))
                }
            }
            item {
                FilledTonalButton(
                    onClick = { onSelect(WatchSleepTimer.EndOfChapter) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.wear_player_sleep_end_of_chapter))
                }
            }
            items(SleepMinuteOptions) { minutes ->
                val selected = current is WatchSleepTimer.Countdown &&
                    (current.remainingSeconds / 60L).toInt() == minutes
                Button(
                    onClick = { onSelect(WatchSleepTimer.Countdown(minutes * 60L)) },
                    colors = if (selected) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.wear_player_sleep_minutes, minutes))
                }
            }
        }
    }
}

@Composable
fun WatchSettingsScreen(
    phoneConnected: Boolean,
    pendingSyncCount: Int,
    usedBytes: Long,
    freeBytes: Long,
    books: List<WatchStoredBook>,
    onSyncNow: () -> Unit,
    onDeleteBook: (WatchStoredBook) -> Unit,
    onDeleteAll: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader {
                    Text(
                        text = stringResource(R.string.wear_settings_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            item {
                Card(onClick = onSyncNow, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(
                            if (phoneConnected) R.string.wear_phone_connected else R.string.wear_phone_disconnected,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (pendingSyncCount > 0) {
                        Text(
                            text = stringResource(R.string.wear_pending_sync, pendingSyncCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.wear_storage_summary,
                            Formatter.formatShortFileSize(context, usedBytes),
                            Formatter.formatShortFileSize(context, freeBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(books, key = { "${it.profileId}:${it.bookId}" }) { book ->
                Card(onClick = { onDeleteBook(book) }, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = Formatter.formatShortFileSize(context, book.totalBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.wear_delete_book),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            if (books.isNotEmpty()) {
                item {
                    FilledTonalButton(onClick = onDeleteAll, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.wear_delete_all), maxLines = 1)
                    }
                }
            }
        }
    }
}

private const val SpeedEpsilon = 0.001f
private const val HundredthsPerUnit = 100
private const val TenthsPerUnit = 10

internal fun nextPlaybackSpeed(current: Float): Float {
    val idx = SpeedOptions.indexOfFirst { (it - current).let { d -> d * d < SpeedEpsilon } }
    return SpeedOptions[(idx + 1) % SpeedOptions.size]
}

private fun formatSpeed(speed: Float): String {
    val hundredths = (speed * HundredthsPerUnit).roundToInt()
    return when {
        hundredths % HundredthsPerUnit == 0 -> (hundredths / HundredthsPerUnit).toString()
        hundredths % TenthsPerUnit == 0 ->
            "${hundredths / HundredthsPerUnit}.${(hundredths / TenthsPerUnit) % TenthsPerUnit}"
        else -> "${hundredths / HundredthsPerUnit}.${hundredths % HundredthsPerUnit}"
    }
}

@Composable
private fun sleepShortLabel(timer: WatchSleepTimer): String = when (timer) {
    WatchSleepTimer.Off -> stringResource(R.string.wear_player_sleep)
    WatchSleepTimer.EndOfChapter -> stringResource(R.string.wear_player_sleep_end_of_chapter)
    is WatchSleepTimer.Countdown -> {
        val mins = ((timer.remainingSeconds + 59L) / 60L).toInt().coerceAtLeast(1)
        stringResource(R.string.wear_player_sleep_minutes, mins)
    }
}
