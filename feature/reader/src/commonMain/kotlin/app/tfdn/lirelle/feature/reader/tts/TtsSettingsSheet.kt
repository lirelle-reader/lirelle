package app.tfdn.lirelle.feature.reader.tts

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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
import app.tfdn.lirelle.core.library.model.TtsVoiceQuality
import app.tfdn.lirelle.core.reader.settings.normalizeLanguageTag
import app.tfdn.lirelle.core.ui.GripSheet
import app.tfdn.lirelle.feature.player.tts.TtsSessionState
import app.tfdn.lirelle.feature.player.tts.TtsSource
import app.tfdn.lirelle.feature.reader.resources.Res
import app.tfdn.lirelle.feature.reader.resources.reader_tts_close
import app.tfdn.lirelle.feature.reader.resources.reader_tts_error_unavailable
import app.tfdn.lirelle.feature.reader.resources.reader_tts_filter_all
import app.tfdn.lirelle.feature.reader.resources.reader_tts_gender_female
import app.tfdn.lirelle.feature.reader.resources.reader_tts_gender_male
import app.tfdn.lirelle.feature.reader.resources.reader_tts_no_voices
import app.tfdn.lirelle.feature.reader.resources.reader_tts_preview
import app.tfdn.lirelle.feature.reader.resources.reader_tts_quality_enhanced
import app.tfdn.lirelle.feature.reader.resources.reader_tts_quality_premium
import app.tfdn.lirelle.feature.reader.resources.reader_tts_sheet_title
import app.tfdn.lirelle.feature.reader.resources.reader_tts_source_device
import app.tfdn.lirelle.feature.reader.resources.reader_tts_source_device_caption
import app.tfdn.lirelle.feature.reader.resources.reader_tts_source_server
import app.tfdn.lirelle.feature.reader.resources.reader_tts_speed_label
import app.tfdn.lirelle.feature.reader.resources.reader_tts_voice_offline
import app.tfdn.lirelle.feature.reader.resources.reader_tts_voice_online
import app.tfdn.lirelle.feature.reader.resources.reader_tts_voices_heading
import kotlin.math.abs
import org.jetbrains.compose.resources.stringResource

internal const val TtsSettingsSheetTag = "reader-tts-settings-sheet"
internal const val TtsSourceToggleTag = "reader-tts-source-toggle"

private val DialogMaxWidth = 520.dp
private val DialogMaxHeight = 640.dp
internal val TtsSpeedPresets = listOf(0.75, 1.0, 1.25, 1.5, 1.75, 2.0)
private const val SpeedEpsilon = 0.02

/** Voice & speed picker for TTS: GripSheet on phones, centered Dialog on tablets. */
@Composable
internal fun TtsSettingsSheet(
    session: TtsSessionState,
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
        TtsSourceHeader(session, actions)
        Text(
            text = stringResource(Res.string.reader_tts_speed_label, formatTtsSpeed(session.speed)),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TtsSpeedPresets.forEach { preset ->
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
        TtsVoicesSection(session, actions)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = actions::closeTtsSettings) {
                WrappingLabel(stringResource(Res.string.reader_tts_close))
            }
        }
    }
}

@Composable
private fun TtsSourceHeader(session: TtsSessionState, actions: ReaderTtsActions) {
    if (session.serverAvailable && session.localAvailable) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TtsSourceToggleTag),
        ) {
            val sources = listOf(
                TtsSource.Server to stringResource(Res.string.reader_tts_source_server),
                TtsSource.Local to stringResource(Res.string.reader_tts_source_device),
            )
            sources.forEachIndexed { index, (source, label) ->
                SegmentedButton(
                    selected = session.source == source,
                    onClick = { actions.switchTtsSource(source, persist = true) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = sources.size),
                    label = { WrappingLabel(label) },
                )
            }
        }
    } else if (!session.serverAvailable && session.source == TtsSource.Local) {
        Text(
            text = stringResource(Res.string.reader_tts_source_device_caption),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScopeVoices(
    session: TtsSessionState,
    actions: ReaderTtsActions,
) {
    val languages = remember(session.voices, session.voiceId, session.bookLanguage) {
        orderedLanguages(session)
    }
    var selectedLang by remember(session.source, session.bookLanguage) {
        mutableStateOf(defaultSelectedLanguage(session, languages))
    }
    val effectiveLang = selectedLang?.takeIf { it in languages }
    if (languages.size > 1) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            languages.forEach { lang ->
                FilterChip(
                    selected = effectiveLang == lang,
                    onClick = { selectedLang = lang },
                    label = { Text(lang) },
                )
            }
            FilterChip(
                selected = effectiveLang == null,
                onClick = { selectedLang = null },
                label = { Text(stringResource(Res.string.reader_tts_filter_all)) },
            )
        }
    }
    val shownVoices = if (effectiveLang == null) {
        session.voices
    } else {
        session.voices.filter { voiceLanguageLabel(it) == effectiveLang }
    }
    val grouped = shownVoices.groupBy(::voiceLanguageLabel)
    grouped.forEach { (language, groupVoices) ->
        if (effectiveLang == null && language.isNotBlank()) {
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

@Composable
private fun TtsVoicesSection(session: TtsSessionState, actions: ReaderTtsActions) {
    when {
        session.voicesLoading -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator()
        }
        session.voicesError -> Text(
            text = stringResource(Res.string.reader_tts_error_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        session.voices.isEmpty() -> Text(
            text = stringResource(Res.string.reader_tts_no_voices),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> ColumnScopeVoices(session, actions)
    }
}

private fun voiceLanguageLabel(voice: TtsVoice): String = voice.language.ifBlank { voice.locale }

private fun orderedLanguages(session: TtsSessionState): List<String> {
    val distinct = session.voices.map(::voiceLanguageLabel).filter { it.isNotBlank() }.distinct()
    val preferred = defaultSelectedLanguage(session, distinct)
    return if (preferred != null && preferred in distinct) {
        listOf(preferred) + distinct.filterNot { it == preferred }
    } else {
        distinct
    }
}

private fun defaultSelectedLanguage(session: TtsSessionState, languages: List<String>): String? {
    val activeVoiceLang = session.voices.firstOrNull { it.id == session.voiceId }?.let(::voiceLanguageLabel)
    if (activeVoiceLang != null && activeVoiceLang in languages) return activeVoiceLang
    val bookLang = normalizeLanguageTag(session.bookLanguage)
    if (bookLang != null) {
        val matchingVoice = session.voices.firstOrNull { normalizeLanguageTag(it.locale) == bookLang }
        val label = matchingVoice?.let(::voiceLanguageLabel)
        if (label != null && label in languages) return label
    }
    return languages.firstOrNull()
}

@Composable
private fun voiceMeta(voice: TtsVoice): String {
    val qualityLabel = when (voice.quality) {
        TtsVoiceQuality.Premium -> stringResource(Res.string.reader_tts_quality_premium)
        TtsVoiceQuality.Enhanced -> stringResource(Res.string.reader_tts_quality_enhanced)
        TtsVoiceQuality.Default -> null
    }
    val networkLabel = if (voice.isLocal) {
        stringResource(
            if (voice.requiresNetwork) Res.string.reader_tts_voice_online else Res.string.reader_tts_voice_offline,
        )
    } else {
        null
    }
    val genderLabel = when (voice.gender.trim().lowercase()) {
        "female" -> stringResource(Res.string.reader_tts_gender_female)
        "male" -> stringResource(Res.string.reader_tts_gender_male)
        "" -> null
        else -> voice.gender.trim()
    }
    return if (voice.isLocal) {
        listOfNotNull(
            voice.locale.takeIf { it.isNotBlank() },
            genderLabel,
            qualityLabel,
            networkLabel,
        ).joinToString(" · ")
    } else {
        listOfNotNull(
            voice.locale.takeIf { it.isNotBlank() },
            genderLabel,
            voice.providerName.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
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
    val meta = voiceMeta(voice)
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
