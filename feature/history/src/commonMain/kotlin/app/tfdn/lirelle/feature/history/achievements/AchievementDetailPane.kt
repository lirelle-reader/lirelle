package app.tfdn.lirelle.feature.history.achievements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.AchievementHint
import app.tfdn.lirelle.core.library.model.AchievementItem
import app.tfdn.lirelle.core.library.model.AchievementRarity
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.achievements_earned_on
import app.tfdn.lirelle.feature.history.resources.achievements_earned_with
import app.tfdn.lirelle.feature.history.resources.achievements_hint_heading
import app.tfdn.lirelle.feature.history.resources.achievements_progress_heading
import app.tfdn.lirelle.feature.history.resources.achievements_ratio
import app.tfdn.lirelle.feature.history.resources.achievements_tier_label
import app.tfdn.lirelle.feature.history.resources.achievements_tiers_heading
import org.jetbrains.compose.resources.stringResource

internal const val AchievementDetailTag = "achievement-detail-pane"

private const val MedallionEarnedAlpha = 0.18f
private const val MedallionBorderAlpha = 0.5f
private const val MedallionLockedAlpha = 0.08f
private const val MedallionIconFraction = 0.52f
private const val CheckBadgeFraction = 0.38f
private const val PillAlpha = 0.15f
private const val HintBgAlpha = 0.08f

/** Circular icon medallion styled by rarity and unlock status. */
@Composable
internal fun AchievementMedallion(
    iconName: String,
    rarity: AchievementRarity,
    earned: Boolean,
    hiddenLocked: Boolean,
    size: Dp = 48.dp,
    showCheckmark: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val accent = rarityColor(rarity)
    val bgColor = if (earned) {
        accent.copy(alpha = MedallionEarnedAlpha)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = MedallionLockedAlpha)
    }
    val iconColor = if (earned) accent else MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bgColor)
                .then(
                    if (earned) {
                        Modifier.border(1.5.dp, accent.copy(alpha = MedallionBorderAlpha), CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = achievementIcon(iconName, hiddenLocked),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(size * MedallionIconFraction),
            )
        }
        if (showCheckmark && earned) {
            val badgeSize = size * CheckBadgeFraction
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(badgeSize),
                )
            }
        }
    }
}

/** Compact tinted rarity pill (or "Secret" when hidden and locked). */
@Composable
internal fun RarityPill(
    rarity: AchievementRarity,
    secret: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val accent = if (secret) MaterialTheme.colorScheme.onSurfaceVariant else rarityColor(rarity)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = PillAlpha),
    ) {
        Text(
            text = rarityLabel(rarity, secret),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** Detail body shown inside a phone [app.tfdn.lirelle.core.ui.GripSheet] or tablet split pane. */
@Composable
internal fun AchievementDetailContent(
    card: AchievementCardModel,
    onOpenBook: (BookId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = card.primary
    val hiddenLocked = primary.hidden && !primary.earned
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(AchievementDetailTag),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DetailHeader(card, primary, hiddenLocked)
        val next = card.nextUpcoming
        val nextProgress = next?.progressPair()
        if (next != null && nextProgress != null) {
            NextTierProgressBlock(nextProgress.first, nextProgress.second, next.rarity)
        }
        val hint = card.hint
        if (hint != null) {
            HintBlock(hint, onOpenBook)
        }
        if (!card.isSeries && primary.earned) {
            StandaloneAwardInfo(primary, onOpenBook)
        }
        if (card.isSeries) {
            TierTimelineSection(card.tiers, onOpenBook)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHeader(
    card: AchievementCardModel,
    primary: AchievementItem,
    hiddenLocked: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AchievementMedallion(
            iconName = primary.iconName,
            rarity = primary.rarity,
            earned = card.anyEarned,
            hiddenLocked = hiddenLocked,
            size = 56.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RarityPill(rarity = primary.rarity, secret = hiddenLocked)
                Text(
                    text = card.categoryLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            Text(
                text = primary.name,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = primary.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NextTierProgressBlock(current: Int, threshold: Int, rarity: AchievementRarity) {
    val fraction = (current.toFloat() / threshold.toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.achievements_progress_heading),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(Res.string.achievements_ratio, formatCount(current), formatCount(threshold)),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = rarityColor(rarity),
            strokeCap = StrokeCap.Round,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HintBlock(hint: AchievementHint, onOpenBook: (BookId) -> Unit) {
    val hintText = formatHintText(hint) ?: return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiary.copy(alpha = HintBgAlpha),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lightbulb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(Res.string.achievements_hint_heading),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = hintText,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (hint.books.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    hint.books.forEach { book ->
                        BookLinkChip(title = book.title, onClick = { onOpenBook(book.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun StandaloneAwardInfo(item: AchievementItem, onOpenBook: (BookId) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item.awardedAt?.let { instant ->
            Text(
                text = stringResource(Res.string.achievements_earned_on, formatAwardDate(instant)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val bookId = item.contextBookId
        val bookTitle = item.contextBookTitle
        if (bookId != null && !bookTitle.isNullOrBlank()) {
            BookLinkChip(
                title = stringResource(Res.string.achievements_earned_with, bookTitle),
                onClick = { onOpenBook(bookId) },
            )
        }
    }
}

@Composable
private fun TierTimelineSection(tiers: List<AchievementItem>, onOpenBook: (BookId) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Text(
            text = stringResource(Res.string.achievements_tiers_heading),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        tiers.forEachIndexed { index, tier ->
            TierTimelineRow(
                tierNumber = tier.tier ?: (index + 1),
                item = tier,
                onOpenBook = onOpenBook,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TierTimelineRow(
    tierNumber: Int,
    item: AchievementItem,
    onOpenBook: (BookId) -> Unit,
) {
    val accent = rarityColor(item.rarity)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = if (item.earned) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (item.earned) accent else MaterialTheme.colorScheme.outline,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (item.earned) FontWeight.SemiBold else FontWeight.Normal,
                )
                RarityPill(rarity = item.rarity)
                Text(
                    text = stringResource(Res.string.achievements_tier_label, tierNumber),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            item.awardedAt?.let { instant ->
                Text(
                    text = stringResource(Res.string.achievements_earned_on, formatAwardDate(instant)),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                )
            }
            val bookId = item.contextBookId
            val bookTitle = item.contextBookTitle
            if (item.earned && bookId != null && !bookTitle.isNullOrBlank()) {
                BookLinkChip(title = bookTitle, onClick = { onOpenBook(bookId) })
            }
        }
    }
}

@Composable
internal fun BookLinkChip(title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
