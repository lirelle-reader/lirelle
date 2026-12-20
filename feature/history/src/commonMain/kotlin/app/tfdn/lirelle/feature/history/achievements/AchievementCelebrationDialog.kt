package app.tfdn.lirelle.feature.history.achievements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.tfdn.lirelle.core.designsystem.WrappingLabel
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.model.AchievementCelebration
import app.tfdn.lirelle.feature.history.resources.Res
import app.tfdn.lirelle.feature.history.resources.achievements_celebration_badge
import app.tfdn.lirelle.feature.history.resources.achievements_celebration_dismiss
import app.tfdn.lirelle.feature.history.resources.achievements_celebration_open_catalogue
import app.tfdn.lirelle.feature.history.resources.achievements_celebration_skip_all
import app.tfdn.lirelle.feature.history.resources.achievements_earned_with
import org.jetbrains.compose.resources.stringResource

internal const val AchievementCelebrationDialogTag = "achievement-celebration-dialog"

private const val BadgeBgAlpha = 0.14f

/** Modal celebration dialog shown when a new BookOrbit achievement is claimed. */
@Composable
fun AchievementCelebrationDialog(
    celebration: AchievementCelebration,
    showSkipAll: Boolean,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
    onSkipAll: () -> Unit,
    onOpenBook: (BookId) -> Unit,
    onOpenCatalogue: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        AchievementCelebrationContent(
            celebration = celebration,
            showSkipAll = showSkipAll,
            onContinue = onContinue,
            onDismiss = onDismiss,
            onSkipAll = onSkipAll,
            onOpenBook = onOpenBook,
            onOpenCatalogue = onOpenCatalogue,
        )
    }
}

@Composable
internal fun AchievementCelebrationContent(
    celebration: AchievementCelebration,
    showSkipAll: Boolean = false,
    onContinue: () -> Unit = {},
    onDismiss: () -> Unit = {},
    onSkipAll: () -> Unit = {},
    onOpenBook: (BookId) -> Unit = {},
    onOpenCatalogue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val achievement = celebration.achievement
    val accent = rarityColor(achievement.rarity)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(AchievementCelebrationDialogTag),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = BadgeBgAlpha),
            ) {
                Text(
                    text = stringResource(
                        Res.string.achievements_celebration_badge,
                        rarityLabel(achievement.rarity),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }

            AchievementMedallion(
                iconName = achievement.iconName,
                rarity = achievement.rarity,
                earned = true,
                hiddenLocked = false,
                size = 80.dp,
            )

            Text(
                text = achievement.name,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )

            Text(
                text = achievement.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            val bookId = achievement.contextBookId
            val bookTitle = achievement.contextBookTitle
            if (bookId != null && !bookTitle.isNullOrBlank()) {
                BookLinkChip(
                    title = stringResource(Res.string.achievements_earned_with, bookTitle),
                    onClick = {
                        onDismiss()
                        onOpenBook(bookId)
                    },
                )
            }

            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            ) {
                WrappingLabel(stringResource(Res.string.achievements_celebration_dismiss))
            }

            TextButton(
                onClick = {
                    onDismiss()
                    onOpenCatalogue()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                WrappingLabel(stringResource(Res.string.achievements_celebration_open_catalogue))
            }

            if (showSkipAll) {
                TextButton(
                    onClick = onSkipAll,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    WrappingLabel(stringResource(Res.string.achievements_celebration_skip_all))
                }
            }
        }
    }
}
