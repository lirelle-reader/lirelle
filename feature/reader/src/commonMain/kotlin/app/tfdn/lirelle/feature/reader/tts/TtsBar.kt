package app.tfdn.lirelle.feature.reader.tts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.SingleLineLabel
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.feature.player.tts.TtsSessionState
import app.tfdn.lirelle.feature.player.tts.TtsSource
import app.tfdn.lirelle.feature.player.tts.TtsStatus
import app.tfdn.lirelle.feature.reader.ReaderPhase
import app.tfdn.lirelle.feature.reader.ReaderUiState
import app.tfdn.lirelle.feature.reader.formatLocaleFloat
import app.tfdn.lirelle.feature.reader.resources.Res
import app.tfdn.lirelle.feature.reader.resources.reader_tts_back_to_speech
import app.tfdn.lirelle.feature.reader.resources.reader_tts_error_unavailable
import app.tfdn.lirelle.feature.reader.resources.reader_tts_next
import app.tfdn.lirelle.feature.reader.resources.reader_tts_pause
import app.tfdn.lirelle.feature.reader.resources.reader_tts_play
import app.tfdn.lirelle.feature.reader.resources.reader_tts_prev
import app.tfdn.lirelle.feature.reader.resources.reader_tts_retry
import app.tfdn.lirelle.feature.reader.resources.reader_tts_settings
import app.tfdn.lirelle.feature.reader.resources.reader_tts_stop
import app.tfdn.lirelle.feature.reader.resources.reader_tts_synthesizing
import app.tfdn.lirelle.feature.reader.resources.reader_tts_use_device_voice
import org.jetbrains.compose.resources.stringResource

internal const val ReaderTtsBarTag = "reader-tts-bar"
internal const val ReaderTtsBackPillTag = "reader-tts-back-pill"

private val BarMaxWidth = 560.dp
private val BarShape = RoundedCornerShape(18.dp)
private val ControlSize = 40.dp

@Composable
internal fun ReaderTtsSlot(
    shown: ReaderUiState,
    actions: ReaderTtsActions,
    modifier: Modifier = Modifier,
) {
    val canOverlay = shown.phase is ReaderPhase.Reading && shown.tts.active
    if (canOverlay && !shown.controlsShown && shown.selection == null) {
        ReaderTtsOverlay(
            tts = shown.tts,
            actions = actions,
            modifier = modifier,
        )
    }
}

/**
 * TTS controls docked under the reader bottom bar while the chrome is shown — matches Read-Along
 * so the reading page stays completely unobstructed when the bars are hidden.
 */
@Composable
internal fun ControlsTtsDock(
    session: TtsSessionState,
    actions: ReaderTtsActions,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ReaderTtsBarTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.widthIn(max = BarMaxWidth).fillMaxWidth()) {
                if (session.status == TtsStatus.Error) {
                    TtsErrorRow(session, actions)
                } else {
                    TtsPlaybackRow(session, actions)
                }
            }
        }
    }
}

/**
 * Unobtrusive floating overlays shown while reader controls are hidden:
 * - "Back to speech" pill when the user turned away from the spoken block.
 * - Non-blocking error banner when synthesis fails (e.g. Kokoro stopped/unreachable).
 * - Compact "Synthesizing…" pill during cold starts (disappears as soon as audio plays).
 * When Playing or Paused with following enabled, nothing covers the book text.
 */
@Composable
internal fun ReaderTtsOverlay(
    tts: ReaderTtsUi,
    actions: ReaderTtsActions,
    modifier: Modifier = Modifier,
) {
    val session = tts.session ?: return
    val showBack = !tts.following
    val showError = session.status == TtsStatus.Error
    val showLoading = session.status == TtsStatus.Loading
    if (!showBack && !showError && !showLoading) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showBack) {
            FilledTonalButton(
                onClick = actions::ttsBackToSpeech,
                modifier = Modifier.testTag(ReaderTtsBackPillTag),
            ) {
                SingleLineLabel(stringResource(Res.string.reader_tts_back_to_speech))
            }
        }
        if (showError) {
            Surface(
                modifier = Modifier
                    .widthIn(max = BarMaxWidth)
                    .fillMaxWidth()
                    .testTag(ReaderTtsBarTag),
                shape = BarShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
            ) {
                TtsErrorRow(session, actions)
            }
        } else if (showLoading && session.source == TtsSource.Server) {
            TtsLoadingPill(actions)
        }
    }
}

@Composable
private fun TtsLoadingPill(actions: ReaderTtsActions) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(Res.string.reader_tts_synthesizing),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f, fill = false),
            )
            IconButton(onClick = actions::ttsStop, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(Res.string.reader_tts_stop))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TtsErrorRow(session: TtsSessionState, actions: ReaderTtsActions) {
    val canFallback = session.source == TtsSource.Server && session.localAvailable
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.reader_tts_error_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (canFallback) {
                FilledTonalButton(
                    onClick = { actions.switchTtsSource(TtsSource.Local, persist = false) },
                ) {
                    WrappingLabel(stringResource(Res.string.reader_tts_use_device_voice))
                }
            }
            TextButton(onClick = actions::ttsRetry) {
                WrappingLabel(stringResource(Res.string.reader_tts_retry))
            }
            IconButton(onClick = actions::ttsStop, modifier = Modifier.size(ControlSize)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(Res.string.reader_tts_stop))
            }
        }
    }
}

@Composable
private fun TtsPlaybackRow(session: TtsSessionState, actions: ReaderTtsActions) {
    val subtitle = if (session.status == TtsStatus.Loading && session.source == TtsSource.Server) {
        stringResource(Res.string.reader_tts_synthesizing)
    } else {
        session.voiceName.orEmpty()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = actions::ttsPreviousBlock, modifier = Modifier.size(ControlSize)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(Res.string.reader_tts_prev))
            }
            FilledIconButton(onClick = actions::ttsPlayPause, modifier = Modifier.size(ControlSize)) {
                when (session.status) {
                    TtsStatus.Loading -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    TtsStatus.Playing -> Icon(
                        Icons.Rounded.Pause,
                        contentDescription = stringResource(Res.string.reader_tts_pause),
                    )
                    TtsStatus.Paused -> Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(Res.string.reader_tts_play),
                    )
                    TtsStatus.Error -> Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = stringResource(Res.string.reader_tts_retry),
                    )
                }
            }
            IconButton(onClick = actions::ttsNextBlock, modifier = Modifier.size(ControlSize)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(Res.string.reader_tts_next))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = actions::openTtsSettings) {
                SingleLineLabel(formatTtsSpeed(session.speed))
            }
            IconButton(onClick = actions::openTtsSettings, modifier = Modifier.size(ControlSize)) {
                Icon(Icons.Rounded.Tune, contentDescription = stringResource(Res.string.reader_tts_settings))
            }
            IconButton(onClick = actions::ttsStop, modifier = Modifier.size(ControlSize)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(Res.string.reader_tts_stop))
            }
        }
    }
}

@Composable
internal fun formatTtsSpeed(speed: Double): String = "${formatLocaleFloat(speed.toFloat())}×"
