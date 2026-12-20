package app.tfdn.lirelle.feature.history.achievements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.achievements_earned_on
import app.tfdn.lirelle.feature.history.resources.achievements_hint_badge
import app.tfdn.lirelle.feature.history.resources.achievements_ratio
import app.tfdn.lirelle.feature.history.resources.achievements_tier_complete
import app.tfdn.lirelle.feature.history.resources.achievements_tier_progress
import app.tfdn.lirelle.feature.history.resources.achievements_tier_progress_numbers
import org.jetbrains.compose.resources.stringResource

private const val SelectedBorderWidth = 2
private const val EarnedBorderAlpha = 0.45f
private const val PartialBorderAlpha = 0.30f
private const val LockedBorderAlpha = 0.55f

/** Single achievement or grouped tiered series card in the catalogue list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AchievementCard(
    card: AchievementCardModel,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val primary = card.primary
    val hiddenLocked = primary.hidden && !primary.earned
    val highestEarned = card.tiers.lastOrNull { it.earned }
    val medallionRarity = highestEarned?.rarity ?: primary.rarity
    val earnedAccent = rarityColor(medallionRarity)
    val border = when {
        selected -> BorderStroke(SelectedBorderWidth.dp, MaterialTheme.colorScheme.primary)
        card.allEarned -> BorderStroke(1.dp, earnedAccent.copy(alpha = EarnedBorderAlpha))
        card.anyEarned -> BorderStroke(1.dp, earnedAccent.copy(alpha = PartialBorderAlpha))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = LockedBorderAlpha))
    }
    val containerColor = if (card.anyEarned) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surface
    }
    val titleColor = if (card.anyEarned) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            AchievementMedallion(
                iconName = primary.iconName,
                rarity = medallionRarity,
                earned = card.anyEarned,
                hiddenLocked = hiddenLocked,
                showCheckmark = card.anyEarned,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = primary.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (card.anyEarned) FontWeight.SemiBold else FontWeight.Medium,
                        color = titleColor,
                    )
                    RarityPill(rarity = primary.rarity, secret = hiddenLocked)
                }
                Text(
                    text = primary.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AchievementCardFooter(card, earnedAccent)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AchievementCardFooter(
    card: AchievementCardModel,
    earnedAccent: androidx.compose.ui.graphics.Color,
) {
    val next = card.nextUpcoming
    val nextProgress = next?.progressPair()
    if (card.isSeries) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TierDots(card)
            val label = when {
                card.allEarned -> stringResource(
                    Res.string.achievements_tier_complete,
                    card.earnedTierCount,
                    card.totalTierCount,
                )
                nextProgress != null -> stringResource(
                    Res.string.achievements_tier_progress_numbers,
                    card.earnedTierCount,
                    card.totalTierCount,
                    formatCount(nextProgress.first),
                    formatCount(nextProgress.second),
                )
                else -> stringResource(
                    Res.string.achievements_tier_progress,
                    card.earnedTierCount,
                    card.totalTierCount,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (card.allEarned) earnedAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else if (card.primary.earned) {
        card.primary.awardedAt?.let { awardedAt ->
            Text(
                text = stringResource(Res.string.achievements_earned_on, formatAwardDate(awardedAt)),
                style = MaterialTheme.typography.labelSmall,
                color = earnedAccent,
            )
        }
    } else if (nextProgress != null) {
        Text(
            text = stringResource(
                Res.string.achievements_ratio,
                formatCount(nextProgress.first),
                formatCount(nextProgress.second),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (next != null && nextProgress != null) {
        val fraction = (nextProgress.first.toFloat() / nextProgress.second.toFloat()).coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = rarityColor(next.rarity),
            strokeCap = StrokeCap.Round,
        )
    }
    if (card.hint != null && formatHintText(card.hint) != null) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(Res.string.achievements_hint_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

@Composable
private fun TierDots(card: AchievementCardModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        card.tiers.forEach { tier ->
            val dotColor = if (tier.earned) rarityColor(tier.rarity) else MaterialTheme.colorScheme.outlineVariant
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
    }
}
