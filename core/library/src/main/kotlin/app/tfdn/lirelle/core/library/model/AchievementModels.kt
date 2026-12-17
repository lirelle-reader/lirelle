package app.tfdn.lirelle.core.library.model

import app.tfdn.lirelle.core.ids.BookId
import kotlin.time.Instant

/** Visual rarity tier of a reading achievement. */
enum class AchievementRarity {
    Common,
    Rare,
    Epic,
    Legendary,
}

/** One achievement in the user's catalogue (standalone or one tier inside a [groupKey] series). */
data class AchievementItem(
    val key: String,
    val groupKey: String?,
    val tier: Int?,
    val categoryKey: String,
    val name: String,
    val description: String,
    val iconName: String,
    val rarity: AchievementRarity,
    val threshold: Int?,
    val hidden: Boolean,
    val sortOrder: Int,
    val earned: Boolean,
    val awardedAt: Instant?,
    val contextBookId: BookId?,
    val contextBookTitle: String?,
    val currentProgress: Int?,
)

/** Category of achievements with earned / total counters. */
data class AchievementCategory(
    val key: String,
    val label: String,
    val earnedCount: Int,
    val totalCount: Int,
    val achievements: List<AchievementItem>,
)

/** Full achievements catalogue returned by the server. */
data class AchievementCatalogue(
    val categories: List<AchievementCategory>,
    val totalEarned: Int,
    val totalAvailable: Int,
    val countingFrom: String? = null,
)

/** Actionable hint for an unearned achievement (localized client-side from [kind] and [values]). */
data class AchievementHint(
    val key: String,
    val kind: String,
    val count: Int? = null,
    val books: List<AchievementHintBook> = emptyList(),
    val values: Map<String, String> = emptyMap(),
)

/** Clickable book referenced inside an [AchievementHint]. */
data class AchievementHintBook(
    val id: BookId,
    val title: String,
)

/** Pending celebration claimed from the server to be shown to the user and acknowledged. */
data class AchievementCelebration(
    val claimId: String,
    val achievement: AchievementItem,
)
