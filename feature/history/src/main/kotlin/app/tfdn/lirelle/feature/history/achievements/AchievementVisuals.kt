package app.tfdn.lirelle.feature.history.achievements

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import app.tfdn.lirelle.core.library.model.AchievementHint
import app.tfdn.lirelle.core.library.model.AchievementItem
import app.tfdn.lirelle.core.library.model.AchievementRarity
import app.tfdn.lirelle.feature.history.R
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private val CommonLight = Color(0xFF64748B)
private val CommonDark = Color(0xFF94A3B8)
private val RareLight = Color(0xFF2563EB)
private val RareDark = Color(0xFF60A5FA)
private val EpicLight = Color(0xFF7C3AED)
private val EpicDark = Color(0xFFA78BFA)
private val LegendaryLight = Color(0xFFD97706)
private val LegendaryDark = Color(0xFFFBBF24)

private val IconMatchers: List<Pair<List<String>, ImageVector>> = listOf(
    listOf("bookmark") to Icons.Rounded.Bookmark,
    listOf("book") to Icons.AutoMirrored.Rounded.MenuBook,
    listOf("flame", "fire") to Icons.Rounded.LocalFireDepartment,
    listOf("star") to Icons.Rounded.Star,
    listOf("heart") to Icons.Rounded.Favorite,
    listOf("calendar") to Icons.Rounded.CalendarMonth,
    listOf("clock", "timer") to Icons.Rounded.Schedule,
    listOf("hourglass") to Icons.Rounded.HourglassBottom,
    listOf("compass") to Icons.Rounded.Explore,
    listOf("globe") to Icons.Rounded.Public,
    listOf("file") to Icons.Rounded.Description,
    listOf("headphone", "audio") to Icons.Rounded.Headphones,
    listOf("highlight", "feather") to Icons.Rounded.Highlight,
    listOf("gauge", "fast") to Icons.Rounded.Speed,
    listOf("device", "tablet", "phone") to Icons.Rounded.Devices,
    listOf("award", "crown") to Icons.Rounded.WorkspacePremium,
    listOf("spark") to Icons.Rounded.AutoAwesome,
)

private val CountHintRes: Map<String, Int> = mapOf(
    "nearly_finished" to R.string.achievements_hint_nearly_finished,
    "long_books" to R.string.achievements_hint_long_books,
    "unrated_finished" to R.string.achievements_hint_unrated_finished,
    "period_unread" to R.string.achievements_hint_period_unread,
    "short_books" to R.string.achievements_hint_short_books,
    "old_books" to R.string.achievements_hint_old_books,
    "language_unread" to R.string.achievements_hint_language_unread,
)

private val PlainHintRes: Map<String, Int> = mapOf(
    "stalled_book" to R.string.achievements_hint_stalled_book,
    "author_unread" to R.string.achievements_hint_author_unread,
    "months_left" to R.string.achievements_hint_months_left,
    "unavailable" to R.string.achievements_hint_unavailable,
)

/** Maps BookOrbit Lucide icon names to rounded Material icons with a trophy fallback. */
internal fun achievementIcon(iconName: String, hiddenLocked: Boolean): ImageVector {
    if (hiddenLocked) return Icons.Rounded.Lock
    return IconMatchers.firstOrNull { (keys, _) -> keys.any { iconName.contains(it) } }?.second
        ?: Icons.Rounded.EmojiEvents
}

/** Returns `(currentProgress, threshold)` when this item has valid measurable progress. */
internal fun AchievementItem.progressPair(): Pair<Int, Int>? {
    val current = currentProgress ?: return null
    val target = threshold ?: return null
    return if (target > 0) current to target else null
}

@Composable
internal fun rarityColor(rarity: AchievementRarity): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (rarity) {
        AchievementRarity.Common -> if (dark) CommonDark else CommonLight
        AchievementRarity.Rare -> if (dark) RareDark else RareLight
        AchievementRarity.Epic -> if (dark) EpicDark else EpicLight
        AchievementRarity.Legendary -> if (dark) LegendaryDark else LegendaryLight
    }
}

@Composable
internal fun rarityLabel(rarity: AchievementRarity, secret: Boolean = false): String = when {
    secret -> stringResource(R.string.achievements_rarity_secret)
    rarity == AchievementRarity.Common -> stringResource(R.string.achievements_rarity_common)
    rarity == AchievementRarity.Rare -> stringResource(R.string.achievements_rarity_rare)
    rarity == AchievementRarity.Epic -> stringResource(R.string.achievements_rarity_epic)
    else -> stringResource(R.string.achievements_rarity_legendary)
}

@Composable
internal fun formatHintText(hint: AchievementHint): String? = when {
    hint.kind == "reading_pace" -> {
        val hours = hint.values["hours"]
        val days = hint.values["days"]
        val eta = hint.values["etaDays"]
        if (hours != null && days != null && eta != null) {
            stringResource(R.string.achievements_hint_reading_pace, hours, days, eta)
        } else {
            null
        }
    }
    hint.kind in CountHintRes -> stringResource(CountHintRes.getValue(hint.kind), hint.count ?: 1)
    hint.kind in PlainHintRes -> stringResource(PlainHintRes.getValue(hint.kind))
    else -> null
}

internal fun formatAwardDate(instant: Instant): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(instant.toJavaInstant())

internal fun formatCount(value: Int): String = NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)
