package app.tfdn.lirelle.feature.book.download

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.ui.fileSize
import app.tfdn.lirelle.feature.book.resources.Res
import app.tfdn.lirelle.feature.book.resources.download_action_anyway
import app.tfdn.lirelle.feature.book.resources.download_action_cancel
import app.tfdn.lirelle.feature.book.resources.download_action_retry
import app.tfdn.lirelle.feature.book.resources.download_action_update
import app.tfdn.lirelle.feature.book.resources.download_update_available
import app.tfdn.lirelle.feature.book.resources.download_update_failed
import app.tfdn.lirelle.feature.book.resources.download_update_network_left
import app.tfdn.lirelle.feature.book.resources.download_update_network_pages
import app.tfdn.lirelle.feature.book.resources.download_update_pages
import app.tfdn.lirelle.feature.book.resources.download_update_progress
import app.tfdn.lirelle.feature.book.resources.download_update_queued
import app.tfdn.lirelle.feature.book.resources.download_update_ready
import app.tfdn.lirelle.feature.book.resources.download_update_wifi_left
import app.tfdn.lirelle.feature.book.resources.download_update_wifi_pages
import org.jetbrains.compose.resources.stringResource

/**
 * What the line under the tiles says of the update of a downloaded book, and what can be done about it:
 * update, cancel, download anyway, retry; nothing for one that only waits for the book to close. An update
 * made of pages says its pages where another says its bytes.
 */
@Composable
internal fun UpdateState.line(): Line = when (this) {
    is UpdateState.Available -> Line(
        text = stringResource(Res.string.download_update_available, fileSize(bytes)),
        action = stringResource(Res.string.download_action_update),
        accent = true,
    )
    is UpdateState.Updating -> Line(
        text = pages?.let { stringResource(Res.string.download_update_pages, it.said()) }
            ?: stringResource(Res.string.download_update_progress, fileSize(receivedBytes), fileSize(totalBytes)),
        action = stringResource(Res.string.download_action_cancel),
    )
    is UpdateState.WaitingForWifi -> Line(
        text = pages?.let { stringResource(Res.string.download_update_wifi_pages, it.said()) }
            ?: stringResource(Res.string.download_update_wifi_left, fileSize(leftBytes)),
        action = stringResource(Res.string.download_action_anyway),
    )
    is UpdateState.Queued -> Line(
        text = when {
            !noNetwork -> stringResource(Res.string.download_update_queued)
            pages != null -> stringResource(Res.string.download_update_network_pages, pages.said())
            else -> stringResource(Res.string.download_update_network_left, fileSize(leftBytes))
        },
        action = stringResource(Res.string.download_action_cancel),
    )
    is UpdateState.Failed -> Line(
        // The reason is a sentence of its own elsewhere: here it follows a colon.
        text = stringResource(
            Res.string.download_update_failed,
            reason.sentence().replaceFirstChar { it.lowercase() },
        ),
        action = stringResource(Res.string.download_action_retry),
        failed = true,
    )
    UpdateState.Ready -> Line(stringResource(Res.string.download_update_ready))
}
