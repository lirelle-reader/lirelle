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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.feature.history.R

private const val SelectedBorderWidth = 2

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
    val border = if (selected) {
        BorderStroke(SelectedBorderWidth.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            AchievementMedallion(
                iconName = primary.iconName,
                rarity = primary.rarity,
                earned = card.anyEarned,
                hiddenLocked = hiddenLocked,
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
                        fontWeight = FontWeight.SemiBold,
                    )
                    RarityPill(rarity = primary.rarity, secret = hiddenLocked)
                }
                Text(
                    text = primary.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AchievementCardFooter(card)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AchievementCardFooter(card: AchievementCardModel) {
    val next = card.nextUpcoming
    val nextProgress = next?.progressPair()
    if (card.isSeries) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TierDots(card)
            val label = if (nextProgress != null) {
                stringResource(
                    R.string.achievements_tier_progress_numbers,
                    card.earnedTierCount,
                    card.totalTierCount,
                    formatCount(nextProgress.first),
                    formatCount(nextProgress.second),
                )
            } else {
                stringResource(R.string.achievements_tier_progress, card.earnedTierCount, card.totalTierCount)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
                text = stringResource(R.string.achievements_hint_badge),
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
