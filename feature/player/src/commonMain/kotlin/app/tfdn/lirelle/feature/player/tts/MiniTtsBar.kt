package app.tfdn.lirelle.feature.player.tts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.ui.BookCover
import app.tfdn.lirelle.feature.player.resources.Res
import app.tfdn.lirelle.feature.player.resources.player_load_retry
import app.tfdn.lirelle.feature.player.resources.player_pause
import app.tfdn.lirelle.feature.player.resources.player_play
import app.tfdn.lirelle.feature.player.resources.tts_action_prev
import app.tfdn.lirelle.feature.player.resources.tts_error_unavailable
import app.tfdn.lirelle.feature.player.resources.tts_mini_subtitle
import app.tfdn.lirelle.feature.player.resources.tts_mini_subtitle_voice
import app.tfdn.lirelle.feature.player.resources.tts_status_synthesizing

const val MiniTtsBarTag = "mini-tts-bar"

private val BarShape = RoundedCornerShape(14.dp)
private val BarMinHeight = 64.dp
private val CoverSize = 48.dp
private val ButtonSize = 44.dp
private const val DismissFraction = 0.4f

/**
 * Shell mini-player bar for an active server-side TTS session: matches Read-Along's mini-player
 * behaviour (tap reopens the EPUB reader on the spoken block, swipe sideways stops playback).
 */
@Composable
internal fun MiniTtsBar(
    state: TtsSessionState,
    onOpenReader: (BookId, FileId?) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val swipe = rememberSwipeToDismissBoxState(positionalThreshold = { width -> width * DismissFraction })
    SwipeToDismissBox(
        state = swipe,
        backgroundContent = {},
        modifier = modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        onDismiss = { onStop() },
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = BarMinHeight)
                .clip(BarShape)
                .clickable(role = Role.Button) { onOpenReader(state.bookId, state.fileId) }
                .testTag(MiniTtsBarTag),
            shape = BarShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BookCover(
                    url = state.coverUrl,
                    title = state.title,
                    shape = CoverShape.Portrait,
                    modifier = Modifier.size(CoverSize),
                    showTitleWhenMissing = false,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MiniTtsSubtitle(state)
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(ButtonSize)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(Res.string.tts_action_prev))
                }
                MiniTtsPlayButton(state.status, onPlayPause)
            }
        }
    }
}

@Composable
private fun MiniTtsSubtitle(state: TtsSessionState) {
    val (text, color) = when (state.status) {
        TtsStatus.Loading -> stringResource(Res.string.tts_status_synthesizing) to MaterialTheme.colorScheme.primary
        TtsStatus.Error -> stringResource(Res.string.tts_error_unavailable) to MaterialTheme.colorScheme.error
        TtsStatus.Playing, TtsStatus.Paused -> {
            val label = state.voiceName?.let {
                stringResource(Res.string.tts_mini_subtitle_voice, it)
            } ?: stringResource(Res.string.tts_mini_subtitle)
            label to MaterialTheme.colorScheme.primary
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.RecordVoiceOver,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MiniTtsPlayButton(status: TtsStatus, onClick: () -> Unit) {
    FilledIconButton(onClick = onClick, modifier = Modifier.size(ButtonSize)) {
        when (status) {
            TtsStatus.Loading -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            TtsStatus.Playing -> Icon(
                Icons.Rounded.Pause,
                contentDescription = stringResource(Res.string.player_pause),
            )
            TtsStatus.Paused -> Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = stringResource(Res.string.player_play),
            )
            TtsStatus.Error -> Icon(
                Icons.Rounded.Refresh,
                contentDescription = stringResource(Res.string.player_load_retry),
            )
        }
    }
}
