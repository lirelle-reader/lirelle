package app.tfdn.lirelle.feature.history.achievements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.library.model.AchievementCatalogue
import app.tfdn.lirelle.core.library.model.AchievementItem
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.achievements_hero_percent
import app.tfdn.lirelle.feature.history.resources.achievements_ratio
import app.tfdn.lirelle.feature.history.resources.achievements_summary_action
import app.tfdn.lirelle.feature.history.resources.achievements_summary_heading
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

internal const val AchievementSummaryCardTag = "achievements-summary-card"

private const val MaxSummaryHighlights = 2
private const val PercentFactor = 100f

/**
 * Compact achievements overview card embedded in the Reading Statistics tab.
 * Shows unlocked ratio, progress bar, up to 2 recent/in-progress highlights, and an action button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AchievementSummaryCard(
    catalogue: AchievementCatalogue,
    onOpenAchievements: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = catalogue.totalAvailable.coerceAtLeast(1)
    val fraction = (catalogue.totalEarned.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val percent = (fraction * PercentFactor).roundToInt()
    val highlights = pickSummaryHighlights(catalogue)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(AchievementSummaryCardTag),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(Res.string.achievements_summary_heading),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(
                        Res.string.achievements_ratio,
                        formatCount(catalogue.totalEarned),
                        formatCount(catalogue.totalAvailable),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.tertiary,
                    strokeCap = StrokeCap.Round,
                )
                Text(
                    text = stringResource(Res.string.achievements_hero_percent, percent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (highlights.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    highlights.forEach { item ->
                        HighlightPill(item)
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenAchievements,
                modifier = Modifier.fillMaxWidth(),
            ) {
                WrappingLabel(stringResource(Res.string.achievements_summary_action))
            }
        }
    }
}

@Composable
private fun HighlightPill(item: AchievementItem) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = achievementIcon(item.iconName, item.hidden && !item.earned),
                contentDescription = null,
                tint = rarityColor(item.rarity),
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = item.name,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private fun pickSummaryHighlights(catalogue: AchievementCatalogue): List<AchievementItem> {
    val all = catalogue.categories.flatMap { it.achievements }
    val recentEarned = all
        .filter { it.earned }
        .sortedByDescending { it.awardedAt }
        .take(MaxSummaryHighlights)
    if (recentEarned.size == MaxSummaryHighlights) return recentEarned
    val inProgress = all
        .filter { !it.earned && !it.hidden && it.progressPair() != null }
        .sortedByDescending { item ->
            val (current, target) = item.progressPair()!!
            current.toFloat() / target.toFloat()
        }
        .take(MaxSummaryHighlights - recentEarned.size)
    return recentEarned + inProgress
}
