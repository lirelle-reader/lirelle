@file:Suppress("TooManyFunctions")

package app.tfdn.lirelle.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.tfdn.lirelle.core.designsystem.LocalWindowWidthClass
import app.tfdn.lirelle.core.designsystem.WindowWidthClass
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.library.model.CawpileScoreMax
import app.tfdn.lirelle.core.library.model.CawpileScoreMin
import app.tfdn.lirelle.core.library.model.CawpileScores
import app.tfdn.lirelle.core.library.model.CawpileSlot
import app.tfdn.lirelle.core.library.model.CawpileVariant
import app.tfdn.lirelle.core.library.model.cawpileScore
import app.tfdn.lirelle.core.library.model.cawpileStars
import app.tfdn.lirelle.core.library.model.cawpileStarsChangedByHand
import app.tfdn.lirelle.core.library.model.formatCawpileScore
import app.tfdn.lirelle.core.library.model.formatRating
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.cawpile_cancel
import app.tfdn.lirelle.core.ui.resources.cawpile_computed_score
import app.tfdn.lirelle.core.ui.resources.cawpile_computed_stars
import app.tfdn.lirelle.core.ui.resources.cawpile_error
import app.tfdn.lirelle.core.ui.resources.cawpile_match
import app.tfdn.lirelle.core.ui.resources.cawpile_progress
import app.tfdn.lirelle.core.ui.resources.cawpile_remove
import app.tfdn.lirelle.core.ui.resources.cawpile_save
import app.tfdn.lirelle.core.ui.resources.cawpile_score_all
import app.tfdn.lirelle.core.ui.resources.cawpile_score_of_ten
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_a
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_a_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_c
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_c_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_e
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_e_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_i
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_i_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_l
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_l_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_p
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_p_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_w
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_fiction_w_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_a
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_a_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_c
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_c_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_e
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_e_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_i
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_i_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_l
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_l_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_p
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_p_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_w
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_nonfiction_w_hint
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_score_action
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_scored
import app.tfdn.lirelle.core.ui.resources.cawpile_slot_unscored
import app.tfdn.lirelle.core.ui.resources.cawpile_stars_removed_by_hand
import app.tfdn.lirelle.core.ui.resources.cawpile_stars_set_by_hand
import app.tfdn.lirelle.core.ui.resources.cawpile_title
import app.tfdn.lirelle.core.ui.resources.cawpile_variant_fiction
import app.tfdn.lirelle.core.ui.resources.cawpile_variant_nonfiction
import app.tfdn.lirelle.core.ui.resources.star_rating_value
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

const val CawpileSheetTag = "cawpile-sheet"
const val CawpileDialogTag = "cawpile-dialog"
const val CawpileSaveTag = "cawpile-save"
const val CawpileRemoveTag = "cawpile-remove"
const val CawpileMatchTag = "cawpile-match"
const val CawpileVariantFictionTag = "cawpile-variant-fiction"
const val CawpileVariantNonFictionTag = "cawpile-variant-nonfiction"

fun cawpileScoreButtonTag(slot: CawpileSlot, score: Int): String =
    "cawpile-score-${slot.name.lowercase()}-$score"

private val DialogMaxWidth = 480.dp
private val DialogCorner = 28.dp
private val SingleRowMinWidth = 340.dp
private const val SingleRowMaxFontScale = 1.25f
private const val SplitScoreIndex = 5
private const val LightFillLuminance = 0.5f

/**
 * Adaptive modal for viewing, editing, matching, or removing a CAWPILE rating: a bottom sheet on
 * compact/medium screens and a centred dialog on expanded (tablet landscape) screens.
 */
@Composable
fun CawpileModal(
    bookTitle: String,
    saved: CawpileRating?,
    currentStars: Float?,
    halfStars: Boolean,
    saving: Boolean,
    error: Boolean,
    onSave: (CawpileVariant, CawpileScores) -> Unit,
    onRemove: () -> Unit,
    onMatch: () -> Unit,
    onDismiss: () -> Unit,
) {
    var variant by remember(saved) { mutableStateOf(saved?.variant ?: CawpileVariant.Fiction) }
    val draft = remember(saved) {
        mutableStateMapOf<CawpileSlot, Int>().apply {
            saved?.scores?.let { existing ->
                CawpileSlot.entries.forEach { slot -> put(slot, existing[slot]) }
            }
        }
    }
    val safeDismiss: () -> Unit = { if (!saving) onDismiss() }

    if (LocalWindowWidthClass.current == WindowWidthClass.Expanded) {
        Dialog(onDismissRequest = safeDismiss) {
            Surface(
                modifier = Modifier
                    .widthIn(max = DialogMaxWidth)
                    .fillMaxWidth()
                    .testTag(CawpileDialogTag),
                shape = RoundedCornerShape(DialogCorner),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                CawpileEditorContent(
                    bookTitle = bookTitle,
                    saved = saved,
                    currentStars = currentStars,
                    halfStars = halfStars,
                    saving = saving,
                    error = error,
                    variant = variant,
                    onVariantChange = { variant = it },
                    draft = draft,
                    onSave = onSave,
                    onRemove = onRemove,
                    onMatch = onMatch,
                    onDismiss = safeDismiss,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    } else {
        GripSheet(
            onDismissRequest = safeDismiss,
            modifier = Modifier.testTag(CawpileSheetTag),
        ) {
            CawpileEditorContent(
                bookTitle = bookTitle,
                saved = saved,
                currentStars = currentStars,
                halfStars = halfStars,
                saving = saving,
                error = error,
                variant = variant,
                onVariantChange = { variant = it },
                draft = draft,
                onSave = onSave,
                onRemove = onRemove,
                onMatch = onMatch,
                onDismiss = safeDismiss,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            )
        }
    }
}

@Suppress("LongMethod", "LongParameterList", "CyclomaticComplexMethod")
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CawpileEditorContent(
    bookTitle: String,
    saved: CawpileRating?,
    currentStars: Float?,
    halfStars: Boolean,
    saving: Boolean,
    error: Boolean,
    onSave: (CawpileVariant, CawpileScores) -> Unit,
    onRemove: () -> Unit,
    onMatch: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    variant: CawpileVariant? = null,
    onVariantChange: ((CawpileVariant) -> Unit)? = null,
    draft: SnapshotStateMap<CawpileSlot, Int>? = null,
) {
    val locale = currentLocaleTag()
    var localVariant by remember(saved) { mutableStateOf(saved?.variant ?: CawpileVariant.Fiction) }
    val localDraft = remember(saved) {
        mutableStateMapOf<CawpileSlot, Int>().apply {
            saved?.scores?.let { existing ->
                CawpileSlot.entries.forEach { slot -> put(slot, existing[slot]) }
            }
        }
    }
    val activeVariant = variant ?: localVariant
    val setVariant = onVariantChange ?: { localVariant = it }
    val activeDraft = draft ?: localDraft

    val completeScores = remember(activeDraft.toMap()) {
        if (activeDraft.size == CawpileSlot.entries.size) {
            CawpileScores(
                c = activeDraft.getValue(CawpileSlot.C),
                a = activeDraft.getValue(CawpileSlot.A),
                w = activeDraft.getValue(CawpileSlot.W),
                p = activeDraft.getValue(CawpileSlot.P),
                i = activeDraft.getValue(CawpileSlot.I),
                l = activeDraft.getValue(CawpileSlot.L),
                e = activeDraft.getValue(CawpileSlot.E),
            )
        } else {
            null
        }
    }
    val liveScore = completeScores?.let(::cawpileScore)
    val liveStars = liveScore?.let { cawpileStars(it, halfStars) }
    val diverged = cawpileStarsChangedByHand(saved, currentStars, halfStars)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(Res.string.cawpile_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            if (bookTitle.isNotBlank()) {
                Text(
                    text = bookTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        VariantSelector(
            selected = activeVariant,
            enabled = !saving,
            onSelect = setVariant,
        )

        if (diverged) {
            DivergedBanner(
                currentStars = currentStars,
                locale = locale,
                enabled = !saving,
                onMatch = onMatch,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CawpileSlot.entries.forEach { slot ->
                SlotScoreRow(
                    slot = slot,
                    variant = activeVariant,
                    value = activeDraft[slot],
                    enabled = !saving,
                    onPick = { picked ->
                        if (activeDraft[slot] == picked) {
                            activeDraft.remove(slot)
                        } else {
                            activeDraft[slot] = picked
                        }
                    },
                )
            }
        }

        SummaryBar(
            doneCount = activeDraft.size,
            liveScore = liveScore,
            liveStars = liveStars,
            locale = locale,
        )

        if (error) {
            Text(
                text = stringResource(Res.string.cawpile_error),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        CawpileActionRow(
            canRemove = saved != null,
            canSave = completeScores != null,
            saving = saving,
            onRemove = onRemove,
            onDismiss = onDismiss,
            onSave = { completeScores?.let { onSave(activeVariant, it) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CawpileActionRow(
    canRemove: Boolean,
    canSave: Boolean,
    saving: Boolean,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (canRemove) {
            TextButton(
                onClick = onRemove,
                enabled = !saving,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag(CawpileRemoveTag),
            ) {
                WrappingLabel(stringResource(Res.string.cawpile_remove))
            }
        }
        TextButton(onClick = onDismiss, enabled = !saving) {
            WrappingLabel(stringResource(Res.string.cawpile_cancel))
        }
        Button(
            onClick = onSave,
            enabled = canSave && !saving,
            modifier = Modifier.testTag(CawpileSaveTag),
        ) {
            WrappingLabel(stringResource(Res.string.cawpile_save))
        }
    }
}

@Composable
private fun VariantSelector(
    selected: CawpileVariant,
    enabled: Boolean,
    onSelect: (CawpileVariant) -> Unit,
) {
    val stack = LocalDensity.current.fontScale >= 1.6f
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (stack) {
            Column(
                modifier = Modifier.padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VariantOption(
                    label = stringResource(Res.string.cawpile_variant_fiction),
                    isSelected = selected == CawpileVariant.Fiction,
                    enabled = enabled,
                    tag = CawpileVariantFictionTag,
                    onClick = { onSelect(CawpileVariant.Fiction) },
                    modifier = Modifier.fillMaxWidth(),
                )
                VariantOption(
                    label = stringResource(Res.string.cawpile_variant_nonfiction),
                    isSelected = selected == CawpileVariant.NonFiction,
                    enabled = enabled,
                    tag = CawpileVariantNonFictionTag,
                    onClick = { onSelect(CawpileVariant.NonFiction) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VariantOption(
                    label = stringResource(Res.string.cawpile_variant_fiction),
                    isSelected = selected == CawpileVariant.Fiction,
                    enabled = enabled,
                    tag = CawpileVariantFictionTag,
                    onClick = { onSelect(CawpileVariant.Fiction) },
                    modifier = Modifier.weight(1f),
                )
                VariantOption(
                    label = stringResource(Res.string.cawpile_variant_nonfiction),
                    isSelected = selected == CawpileVariant.NonFiction,
                    enabled = enabled,
                    tag = CawpileVariantNonFictionTag,
                    onClick = { onSelect(CawpileVariant.NonFiction) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun VariantOption(
    label: String,
    isSelected: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .testTag(tag)
            .semantics { selected = isSelected },
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
    ) {
        Box(
            modifier = Modifier
                .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DivergedBanner(
    currentStars: Float?,
    locale: String,
    enabled: Boolean,
    onMatch: () -> Unit,
) {
    val note = if (currentStars != null) {
        stringResource(Res.string.cawpile_stars_set_by_hand, formatRating(currentStars, locale))
    } else {
        stringResource(Res.string.cawpile_stars_removed_by_hand)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(
                onClick = onMatch,
                enabled = enabled,
                modifier = Modifier.testTag(CawpileMatchTag),
            ) {
                WrappingLabel(stringResource(Res.string.cawpile_match))
            }
        }
    }
}

@Composable
private fun SlotScoreRow(
    slot: CawpileSlot,
    variant: CawpileVariant,
    value: Int?,
    enabled: Boolean,
    onPick: (Int) -> Unit,
) {
    val name = stringResource(slotNameRes(variant, slot))
    val hint = stringResource(slotHintRes(variant, slot))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = slot.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = value?.let { stringResource(Res.string.cawpile_slot_scored, it) }
                    ?: stringResource(Res.string.cawpile_slot_unscored),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = value?.let { cawpileScoreColor(it.toDouble()) }
                    ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ScorePickerGrid(
            slot = slot,
            slotName = name,
            selected = value,
            enabled = enabled,
            onPick = onPick,
        )
    }
}

@Composable
private fun ScorePickerGrid(
    slot: CawpileSlot,
    slotName: String,
    selected: Int?,
    enabled: Boolean,
    onPick: (Int) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val singleRow = maxWidth >= SingleRowMinWidth && fontScale <= SingleRowMaxFontScale
        if (singleRow) {
            ScoreButtonRow(
                slot = slot,
                slotName = slotName,
                values = CawpileScoreMin..CawpileScoreMax,
                selected = selected,
                enabled = enabled,
                onPick = onPick,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ScoreButtonRow(
                    slot = slot,
                    slotName = slotName,
                    values = CawpileScoreMin..SplitScoreIndex,
                    selected = selected,
                    enabled = enabled,
                    onPick = onPick,
                )
                ScoreButtonRow(
                    slot = slot,
                    slotName = slotName,
                    values = (SplitScoreIndex + 1)..CawpileScoreMax,
                    selected = selected,
                    enabled = enabled,
                    onPick = onPick,
                )
            }
        }
    }
}

@Composable
private fun ScoreButtonRow(
    slot: CawpileSlot,
    slotName: String,
    values: IntRange,
    selected: Int?,
    enabled: Boolean,
    onPick: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (score in values) {
            val isSelected = selected == score
            val description = stringResource(Res.string.cawpile_slot_score_action, slotName, score)
            val fill = if (isSelected) {
                cawpileScoreColor(score.toDouble())
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            }
            val textColor = when {
                !isSelected -> MaterialTheme.colorScheme.onSurface
                fill.luminance() > LightFillLuminance -> Color.Black
                else -> Color.White
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp)
                    .testTag(cawpileScoreButtonTag(slot, score))
                    .semantics {
                        contentDescription = description
                        this.selected = isSelected
                    },
                shape = RoundedCornerShape(8.dp),
                color = fill,
            ) {
                Box(
                    modifier = Modifier
                        .clickable(enabled = enabled, role = Role.Button) { onPick(score) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = score.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryBar(
    doneCount: Int,
    liveScore: Double?,
    liveStars: Float?,
    locale: String,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (liveScore != null && liveStars != null) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column {
                    Text(
                        text = stringResource(Res.string.cawpile_score_of_ten, formatCawpileScore(liveScore, locale)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cawpileScoreColor(liveScore),
                    )
                    Text(
                        text = stringResource(Res.string.cawpile_computed_score),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(Res.string.star_rating_value, formatRating(liveStars, locale)),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.cawpile_computed_stars),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(Res.string.cawpile_score_all),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(Res.string.cawpile_progress, doneCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private val FictionNames: Map<CawpileSlot, StringResource> = mapOf(
    CawpileSlot.C to Res.string.cawpile_slot_fiction_c,
    CawpileSlot.A to Res.string.cawpile_slot_fiction_a,
    CawpileSlot.W to Res.string.cawpile_slot_fiction_w,
    CawpileSlot.P to Res.string.cawpile_slot_fiction_p,
    CawpileSlot.I to Res.string.cawpile_slot_fiction_i,
    CawpileSlot.L to Res.string.cawpile_slot_fiction_l,
    CawpileSlot.E to Res.string.cawpile_slot_fiction_e,
)

private val NonFictionNames: Map<CawpileSlot, StringResource> = mapOf(
    CawpileSlot.C to Res.string.cawpile_slot_nonfiction_c,
    CawpileSlot.A to Res.string.cawpile_slot_nonfiction_a,
    CawpileSlot.W to Res.string.cawpile_slot_nonfiction_w,
    CawpileSlot.P to Res.string.cawpile_slot_nonfiction_p,
    CawpileSlot.I to Res.string.cawpile_slot_nonfiction_i,
    CawpileSlot.L to Res.string.cawpile_slot_nonfiction_l,
    CawpileSlot.E to Res.string.cawpile_slot_nonfiction_e,
)

private val FictionHints: Map<CawpileSlot, StringResource> = mapOf(
    CawpileSlot.C to Res.string.cawpile_slot_fiction_c_hint,
    CawpileSlot.A to Res.string.cawpile_slot_fiction_a_hint,
    CawpileSlot.W to Res.string.cawpile_slot_fiction_w_hint,
    CawpileSlot.P to Res.string.cawpile_slot_fiction_p_hint,
    CawpileSlot.I to Res.string.cawpile_slot_fiction_i_hint,
    CawpileSlot.L to Res.string.cawpile_slot_fiction_l_hint,
    CawpileSlot.E to Res.string.cawpile_slot_fiction_e_hint,
)

private val NonFictionHints: Map<CawpileSlot, StringResource> = mapOf(
    CawpileSlot.C to Res.string.cawpile_slot_nonfiction_c_hint,
    CawpileSlot.A to Res.string.cawpile_slot_nonfiction_a_hint,
    CawpileSlot.W to Res.string.cawpile_slot_nonfiction_w_hint,
    CawpileSlot.P to Res.string.cawpile_slot_nonfiction_p_hint,
    CawpileSlot.I to Res.string.cawpile_slot_nonfiction_i_hint,
    CawpileSlot.L to Res.string.cawpile_slot_nonfiction_l_hint,
    CawpileSlot.E to Res.string.cawpile_slot_nonfiction_e_hint,
)

private fun slotNameRes(variant: CawpileVariant, slot: CawpileSlot): StringResource =
    (if (variant == CawpileVariant.Fiction) FictionNames else NonFictionNames).getValue(slot)

private fun slotHintRes(variant: CawpileVariant, slot: CawpileSlot): StringResource =
    (if (variant == CawpileVariant.Fiction) FictionHints else NonFictionHints).getValue(slot)
