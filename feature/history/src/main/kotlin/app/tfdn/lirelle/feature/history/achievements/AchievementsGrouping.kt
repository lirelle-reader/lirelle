package app.tfdn.lirelle.feature.history.achievements

import app.tfdn.lirelle.core.library.model.AchievementCatalogue
import app.tfdn.lirelle.core.library.model.AchievementHint
import app.tfdn.lirelle.core.library.model.AchievementItem

/** Status filter applied to the achievements catalogue. */
enum class AchievementStatusFilter {
    All,
    Earned,
    Upcoming,
}

/**
 * Display model for either a standalone achievement or a grouped tiered series (`groupKey != null`).
 *
 * @property primary The representative tier shown on the card (next unearned tier when one has progress,
 *   otherwise the highest earned tier, otherwise the first tier).
 * @property tiers All tiers of the series sorted ascending (size 1 for standalone achievements).
 */
data class AchievementCardModel(
    val id: String,
    val categoryKey: String,
    val categoryLabel: String,
    val primary: AchievementItem,
    val tiers: List<AchievementItem>,
    val hint: AchievementHint?,
) {
    val isSeries: Boolean get() = tiers.size > 1
    val earnedTierCount: Int get() = tiers.count { it.earned }
    val totalTierCount: Int get() = tiers.size
    val allEarned: Boolean get() = earnedTierCount == totalTierCount
    val anyEarned: Boolean get() = earnedTierCount > 0
    val nextUpcoming: AchievementItem? get() = tiers.firstOrNull { !it.earned }
}

/**
 * Groups tiered achievements sharing a `groupKey` into evolving cards and applies category + status filters.
 */
internal fun groupAchievements(
    catalogue: AchievementCatalogue,
    hints: List<AchievementHint>,
    selectedCategoryKey: String?,
    statusFilter: AchievementStatusFilter,
): List<AchievementCardModel> {
    val hintsByKey = hints.associateBy { it.key }
    val categories = if (selectedCategoryKey == null) {
        catalogue.categories
    } else {
        catalogue.categories.filter { it.key == selectedCategoryKey }
    }
    return categories.flatMap { category ->
        buildCategoryCards(category.key, category.label, category.achievements, hintsByKey)
    }.filter { card ->
        when (statusFilter) {
            AchievementStatusFilter.All -> true
            AchievementStatusFilter.Earned -> card.anyEarned
            AchievementStatusFilter.Upcoming -> !card.allEarned
        }
    }
}

private fun buildCategoryCards(
    categoryKey: String,
    categoryLabel: String,
    items: List<AchievementItem>,
    hintsByKey: Map<String, AchievementHint>,
): List<AchievementCardModel> {
    val sorted = items.sortedBy { it.sortOrder }
    val seenGroups = mutableSetOf<String>()
    val result = mutableListOf<AchievementCardModel>()
    for (item in sorted) {
        val groupKey = item.groupKey
        if (groupKey == null) {
            result += AchievementCardModel(
                id = item.key,
                categoryKey = categoryKey,
                categoryLabel = categoryLabel,
                primary = item,
                tiers = listOf(item),
                hint = hintsByKey[item.key],
            )
        } else if (seenGroups.add(groupKey)) {
            val tiers = sorted
                .filter { it.groupKey == groupKey }
                .sortedWith(compareBy<AchievementItem> { it.tier ?: Int.MAX_VALUE }.thenBy { it.sortOrder })
            val primary = pickPrimaryTier(tiers)
            val hint = tiers.firstNotNullOfOrNull { hintsByKey[it.key] }
            result += AchievementCardModel(
                id = "group:$categoryKey:$groupKey",
                categoryKey = categoryKey,
                categoryLabel = categoryLabel,
                primary = primary,
                tiers = tiers,
                hint = hint,
            )
        }
    }
    return result
}

private fun pickPrimaryTier(tiers: List<AchievementItem>): AchievementItem {
    val nextUnearned = tiers.firstOrNull { !it.earned }
    val highestEarned = tiers.lastOrNull { it.earned }
    return when {
        nextUnearned != null && nextUnearned.currentProgress != null -> nextUnearned
        highestEarned != null -> highestEarned
        else -> tiers.first()
    }
}
