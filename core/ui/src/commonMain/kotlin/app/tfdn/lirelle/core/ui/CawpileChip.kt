package app.tfdn.lirelle.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tfdn.lirelle.core.library.model.CawpileRating
import app.tfdn.lirelle.core.library.model.cawpileStarsChangedByHand
import app.tfdn.lirelle.core.library.model.formatCawpileScore
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.cawpile_chip_description_diverged
import app.tfdn.lirelle.core.ui.resources.cawpile_chip_description_empty
import app.tfdn.lirelle.core.ui.resources.cawpile_chip_description_scored
import app.tfdn.lirelle.core.ui.resources.cawpile_chip_rate
import app.tfdn.lirelle.core.ui.resources.cawpile_chip_scored
import app.tfdn.lirelle.core.ui.resources.cawpile_chip_short
import org.jetbrains.compose.resources.stringResource

const val CawpileChipTag = "cawpile-chip"

private val ScoreLowLight = Color(0xFFC62828)
private val ScoreLowDark = Color(0xFFEF5350)
private val ScoreMidLowLight = Color(0xFFD87214)
private val ScoreMidLowDark = Color(0xFFFFA726)
private val ScoreMidHighLight = Color(0xFFB8860B)
private val ScoreMidHighDark = Color(0xFFFFCA28)
private val ScoreHighLight = Color(0xFF2E7D32)
private val ScoreHighDark = Color(0xFF66BB6A)

private const val LowThreshold = 3.5
private const val MidLowThreshold = 5.5
private const val MidHighThreshold = 7.5
private const val DarkSurfaceLuminance = 0.5f

@Composable
internal fun cawpileScoreColor(score: Double): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < DarkSurfaceLuminance
    return when {
        score <= LowThreshold -> if (dark) ScoreLowDark else ScoreLowLight
        score <= MidLowThreshold -> if (dark) ScoreMidLowDark else ScoreMidLowLight
        score <= MidHighThreshold -> if (dark) ScoreMidHighDark else ScoreMidHighLight
        else -> if (dark) ScoreHighDark else ScoreHighLight
    }
}

/**
 * Secondary pill showing the CAWPILE score (or prompt when unscored). When [onClick] is null,
 * renders as a read-only pill (used when a book's rating field is locked on the server).
 */
@Composable
fun CawpileChip(
    cawpile: CawpileRating?,
    currentStars: Float?,
    halfStars: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compactEmptyLabel: Boolean = true,
    enabled: Boolean = true,
) {
    val scoreText = cawpile?.let { formatCawpileScore(it.score, currentLocaleTag()) }
    val diverged = cawpileStarsChangedByHand(cawpile, currentStars, halfStars)
    val label = chipLabel(scoreText, compactEmptyLabel)
    val description = chipDescription(scoreText, diverged)
    val borderColor = chipBorderColor(diverged, clickable = onClick != null)
    val containerColor = if (diverged) {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val clickModifier = onClick?.let { Modifier.clickable(enabled = enabled, role = Role.Button, onClick = it) }
        ?: Modifier

    Surface(
        modifier = modifier
            .testTag(CawpileChipTag)
            .semantics(mergeDescendants = true) { contentDescription = description },
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = clickModifier
                .heightIn(min = 36.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (cawpile != null) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(cawpileScoreColor(cawpile.score)),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun chipLabel(scoreText: String?, compactEmptyLabel: Boolean): String = when {
    scoreText != null -> stringResource(Res.string.cawpile_chip_scored, scoreText)
    compactEmptyLabel -> stringResource(Res.string.cawpile_chip_short)
    else -> stringResource(Res.string.cawpile_chip_rate)
}

@Composable
private fun chipDescription(scoreText: String?, diverged: Boolean): String = when {
    scoreText != null && diverged -> stringResource(Res.string.cawpile_chip_description_diverged, scoreText)
    scoreText != null -> stringResource(Res.string.cawpile_chip_description_scored, scoreText)
    else -> stringResource(Res.string.cawpile_chip_description_empty)
}

@Composable
private fun chipBorderColor(diverged: Boolean, clickable: Boolean): Color = when {
    diverged -> MaterialTheme.colorScheme.tertiary
    clickable -> MaterialTheme.colorScheme.outline
    else -> MaterialTheme.colorScheme.outlineVariant
}
