package app.tfdn.lirelle.feature.settings.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.ui.SettingsPageFrame
import app.tfdn.lirelle.core.watch.WatchConnectionState
import app.tfdn.lirelle.core.watch.WatchStoredBook
import app.tfdn.lirelle.core.watch.WatchTransferState
import app.tfdn.lirelle.feature.settings.resources.Res
import app.tfdn.lirelle.feature.settings.resources.settings_watch
import app.tfdn.lirelle.feature.settings.resources.watch_book_remove
import app.tfdn.lirelle.feature.settings.resources.watch_books_empty
import app.tfdn.lirelle.feature.settings.resources.watch_books_section
import app.tfdn.lirelle.feature.settings.resources.watch_status_connected
import app.tfdn.lirelle.feature.settings.resources.watch_status_connecting
import app.tfdn.lirelle.feature.settings.resources.watch_status_disconnected
import app.tfdn.lirelle.feature.settings.resources.watch_status_none
import app.tfdn.lirelle.feature.settings.resources.watch_storage_summary
import app.tfdn.lirelle.feature.settings.resources.watch_sync_now
import app.tfdn.lirelle.feature.settings.resources.watch_transfer_cancel
import app.tfdn.lirelle.feature.settings.resources.watch_transfer_progress
import app.tfdn.lirelle.feature.settings.resources.watch_transfers_section
import dev.zacsweers.metrox.viewmodel.metroViewModel
import org.jetbrains.compose.resources.stringResource

private const val BytesPerMegabyte = 1024L * 1024L
private const val BytesPerGigabyte = 1024L * 1024L * 1024L
private const val PercentScale = 100

/** Route for the Smartwatch settings page (shown only on Android when Wear OS watch support is active). */
@Composable
fun WatchSettingsRoute(onBack: (() -> Unit)?) {
    val viewModel = metroViewModel<WatchSettingsViewModel>()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle()
    val books by viewModel.booksOnWatch.collectAsStateWithLifecycle()
    val transfers by viewModel.activeTransfers.collectAsStateWithLifecycle()
    WatchSettingsScreen(
        connection = connection,
        books = books,
        transfers = transfers.values.toList(),
        onSyncNow = viewModel::syncNow,
        onCancelTransfer = viewModel::cancelTransfer,
        onRemoveBook = viewModel::removeFromWatch,
        onBack = onBack,
    )
}

@Composable
internal fun WatchSettingsScreen(
    connection: WatchConnectionState,
    books: List<WatchStoredBook>,
    transfers: List<WatchTransferState>,
    onSyncNow: () -> Unit,
    onCancelTransfer: (String) -> Unit,
    onRemoveBook: (String) -> Unit,
    onBack: (() -> Unit)?,
) {
    SettingsPageFrame(title = stringResource(Res.string.settings_watch), onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WatchBluetoothPermissionBanner(onPermissionGranted = onSyncNow)
            WatchStatusCard(connection = connection, onSyncNow = onSyncNow)

            if (transfers.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.watch_transfers_section),
                    style = MaterialTheme.typography.titleSmall,
                )
                transfers.forEach { transfer ->
                    WatchTransferRow(transfer = transfer, onCancel = { onCancelTransfer(transfer.bookId) })
                }
            }

            Text(
                text = stringResource(Res.string.watch_books_section),
                style = MaterialTheme.typography.titleSmall,
            )
            if (books.isEmpty()) {
                Text(
                    text = stringResource(Res.string.watch_books_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                books.forEach { book ->
                    WatchStoredBookRow(book = book, onRemove = { onRemoveBook(book.bookId) })
                }
            }
        }
    }
}

@Composable
private fun WatchStatusCard(
    connection: WatchConnectionState,
    onSyncNow: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (connection) {
                            WatchConnectionState.NoPairedWatch -> stringResource(Res.string.watch_status_none)
                            is WatchConnectionState.Disconnected -> connection.deviceName
                            is WatchConnectionState.Connecting -> connection.deviceName
                            is WatchConnectionState.Connected -> connection.deviceName
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when (connection) {
                            WatchConnectionState.NoPairedWatch -> ""
                            is WatchConnectionState.Disconnected -> stringResource(Res.string.watch_status_disconnected)
                            is WatchConnectionState.Connecting -> stringResource(Res.string.watch_status_connecting)
                            is WatchConnectionState.Connected -> stringResource(Res.string.watch_status_connected)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (connection !is WatchConnectionState.NoPairedWatch) {
                    OutlinedButton(onClick = onSyncNow) {
                        Text(text = stringResource(Res.string.watch_sync_now))
                    }
                }
            }
            if (connection is WatchConnectionState.Connected) {
                val total = (connection.usedStorageBytes + connection.freeStorageBytes).coerceAtLeast(1L)
                val fraction = (connection.usedStorageBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(
                        Res.string.watch_storage_summary,
                        formatCompactBytes(connection.usedStorageBytes),
                        formatCompactBytes(connection.freeStorageBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WatchTransferRow(
    transfer: WatchTransferState,
    onCancel: () -> Unit,
) {
    val pct = if (transfer.totalBytes > 0L) {
        ((transfer.bytesReceived * PercentScale) / transfer.totalBytes).toInt().coerceIn(0, PercentScale)
    } else {
        0
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = transfer.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) {
                    Text(text = stringResource(Res.string.watch_transfer_cancel))
                }
            }
            LinearProgressIndicator(
                progress = { pct / PercentScale.toFloat() },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(Res.string.watch_transfer_progress, pct),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WatchStoredBookRow(
    book: WatchStoredBook,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                    text = formatCompactBytes(book.totalBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRemove) {
                Text(text = stringResource(Res.string.watch_book_remove))
            }
        }
    }
}

private const val TenthsPerUnit = 10L

private fun formatCompactBytes(bytes: Long): String = when {
    bytes >= BytesPerGigabyte -> {
        val tenths = (bytes * TenthsPerUnit) / BytesPerGigabyte
        "${tenths / TenthsPerUnit}.${tenths % TenthsPerUnit} GB"
    }
    else -> "${(bytes / BytesPerMegabyte).coerceAtLeast(0L)} MB"
}
