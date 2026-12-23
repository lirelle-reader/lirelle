package app.tfdn.lirelle.feature.book.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.BookDetail
import app.tfdn.lirelle.core.library.model.MediaProfile
import app.tfdn.lirelle.core.watch.WatchAudioKind
import app.tfdn.lirelle.core.watch.WatchConnectionState
import app.tfdn.lirelle.core.watch.WatchSendResult
import app.tfdn.lirelle.core.watch.WatchTransferState
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.book_watch_cancel
import app.tfdn.lirelle.feature.book.resources.book_watch_error_failed
import app.tfdn.lirelle.feature.book.resources.book_watch_error_no_audio
import app.tfdn.lirelle.feature.book.resources.book_watch_error_permission
import app.tfdn.lirelle.feature.book.resources.book_watch_error_unavailable
import app.tfdn.lirelle.feature.book.resources.book_watch_on_watch
import app.tfdn.lirelle.feature.book.resources.book_watch_remove
import app.tfdn.lirelle.feature.book.resources.book_watch_send
import app.tfdn.lirelle.feature.book.resources.book_watch_sending
import org.jetbrains.compose.resources.stringResource

const val WatchBookActionTag = "book-watch-action"
private const val PercentScale = 100

/** UI snapshot of smartwatch availability and status for one book. */
data class WatchBookPart(
    val connection: WatchConnectionState = WatchConnectionState.NoPairedWatch,
    val onWatch: Boolean = false,
    val transfer: WatchTransferState? = null,
    val sending: Boolean = false,
    val sendError: WatchSendResult? = null,
    val onSend: (BookId, WatchAudioKind) -> Unit = { _, _ -> },
    val onCancel: (BookId) -> Unit = {},
    val onRemove: (BookId) -> Unit = {},
)

/**
 * Renders the "Send to watch" / transfer progress / "On watch" control for audio and read-along books.
 *
 * Strictly hidden on iOS (`UnsupportedWatchBridge` always emits [WatchConnectionState.NoPairedWatch]) and
 * on Android devices without a paired Wear OS watch.
 */
@Composable
internal fun WatchBookAction(
    book: BookDetail,
    watch: WatchBookPart,
    modifier: Modifier = Modifier,
) {
    val kind = watchAudioKindFor(book) ?: return
    val hasWatch = watch.connection !is WatchConnectionState.NoPairedWatch ||
        watch.onWatch ||
        watch.transfer != null
    if (!hasWatch) return

    when {
        watch.transfer != null -> {
            val pct = if (watch.transfer.totalBytes > 0L) {
                ((watch.transfer.bytesReceived * PercentScale) / watch.transfer.totalBytes)
                    .toInt()
                    .coerceIn(0, PercentScale)
            } else {
                0
            }
            Card(modifier = modifier.fillMaxWidth().testTag(WatchBookActionTag)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Watch, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(Res.string.book_watch_sending, pct),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { watch.onCancel(book.id) }) {
                        Text(text = stringResource(Res.string.book_watch_cancel))
                    }
                }
            }
        }
        watch.onWatch -> {
            Card(modifier = modifier.fillMaxWidth().testTag(WatchBookActionTag)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Watch, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(Res.string.book_watch_on_watch),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { watch.onRemove(book.id) }) {
                        Text(text = stringResource(Res.string.book_watch_remove))
                    }
                }
            }
        }
        else -> {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilledTonalButton(
                    onClick = { watch.onSend(book.id, kind) },
                    enabled = !watch.sending,
                    modifier = Modifier.fillMaxWidth().testTag(WatchBookActionTag),
                ) {
                    Icon(Icons.Outlined.Watch, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(Res.string.book_watch_send),
                        modifier = Modifier.padding(start = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                watch.sendError?.let { error ->
                    WatchSendErrorText(error)
                }
            }
        }
    }
}

@Composable
private fun WatchSendErrorText(error: WatchSendResult) {
    val message = when (error) {
        WatchSendResult.WatchUnavailable -> stringResource(Res.string.book_watch_error_unavailable)
        WatchSendResult.PermissionRequired -> stringResource(Res.string.book_watch_error_permission)
        WatchSendResult.NoAudioAvailable -> stringResource(Res.string.book_watch_error_no_audio)
        is WatchSendResult.Failed -> stringResource(Res.string.book_watch_error_failed, error.reason)
        is WatchSendResult.Started,
        WatchSendResult.AlreadyOnWatch,
        -> null
    } ?: return
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

private fun watchAudioKindFor(book: BookDetail): WatchAudioKind? = when {
    book.hasAudioFiles -> WatchAudioKind.Audiobook
    book.media == MediaProfile.ReadAlong -> WatchAudioKind.MediaOverlay
    else -> null
}
