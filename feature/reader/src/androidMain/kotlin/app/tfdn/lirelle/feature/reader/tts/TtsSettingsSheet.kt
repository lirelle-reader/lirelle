package app.tfdn.lirelle.feature.reader.tts

import app.tfdn.lirelle.feature.reader.resources.Res
import app.tfdn.lirelle.feature.reader.resources.reader_tts_close
import app.tfdn.lirelle.feature.reader.resources.reader_tts_error_unavailable
import app.tfdn.lirelle.feature.reader.resources.reader_tts_preview
import app.tfdn.lirelle.feature.reader.resources.reader_tts_sheet_title
import app.tfdn.lirelle.feature.reader.resources.reader_tts_speed_label
import app.tfdn.lirelle.feature.reader.resources.reader_tts_voices_heading

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.TtsVoice
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.player.tts.TtsSessionState
import kotlin.math.abs

internal const val TtsSettingsSheetTag = "reader-tts-settings-sheet"

private val DialogMaxWidth = 520.dp
private val DialogMaxHeight = 640.dp
private val SpeedPresets = listOf(0.75, 1.0, 1.25, 1.5, 1.75, 2.0)
private const val SpeedEpsilon = 0.02

/** Voice & speed picker for server-side TTS: GripSheet on phones, centered Dialog on tablets. */
@Composable
internal actual fun TtsSettingsSheet(
    session: PlayerTtsSession,
    actions: ReaderTtsActions,
) {
    if (LocalWindowWidthClass.current == WindowWidthClass.Expanded) {
        Dialog(
            onDismissRequest = actions::closeTtsSettings,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = DialogMaxWidth)
                    .heightIn(max = DialogMaxHeight)
                    .fillMaxWidth()
                    .testTag(TtsSettingsSheetTag),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                TtsSettingsContent(session, actions, Modifier.padding(24.dp))
            }
        }
    } else {
        GripSheet(
            onDismissRequest = actions::closeTtsSettings,
            modifier = Modifier.testTag(TtsSettingsSheetTag),
        ) {
            TtsSettingsContent(session, actions, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TtsSettingsContent(
    session: TtsSessionState,
    actions: ReaderTtsActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(Res.string.reader_tts_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(Res.string.reader_tts_speed_label, formatTtsSpeed(session.speed)),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SpeedPresets.forEach { preset ->
                FilterChip(
                    selected = abs(session.speed - preset) < SpeedEpsilon,
                    onClick = { actions.setTtsSpeed(preset) },
                    label = { Text(formatTtsSpeed(preset)) },
                )
            }
        }

        Text(
            text = stringResource(Res.string.reader_tts_voices_heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )

        when {
            session.voicesLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            session.voicesError -> Text(
                text = stringResource(Res.string.reader_tts_error_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            else -> {
                val grouped = session.voices.groupBy { it.language.ifBlank { it.locale } }
                grouped.forEach { (language, groupVoices) ->
                    if (language.isNotBlank()) {
                        Text(
                            text = language,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    groupVoices.forEach { voice ->
                        VoiceRow(
                            voice = voice,
                            selected = voice.id == session.voiceId,
                            previewing = voice.id == session.previewingVoiceId,
                            onSelect = { actions.selectTtsVoice(voice) },
                            onPreview = { actions.previewTtsVoice(voice) },
                        )
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = actions::closeTtsSettings) {
                WrappingLabel(stringResource(Res.string.reader_tts_close))
            }
        }
    }
}

@Composable
private fun VoiceRow(
    voice: TtsVoice,
    selected: Boolean,
    previewing: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
) {
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val border = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected },
        shape = RoundedCornerShape(12.dp),
        color = container,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = voice.shortName.ifBlank { voice.name },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                val meta = listOf(voice.locale, voice.gender, voice.providerName)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedButton(onClick = onPreview, enabled = !previewing) {
                if (previewing) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    WrappingLabel(stringResource(Res.string.reader_tts_preview))
                }
            }
        }
    }
}
