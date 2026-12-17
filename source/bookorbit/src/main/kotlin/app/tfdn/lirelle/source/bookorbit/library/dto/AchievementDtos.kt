package app.tfdn.lirelle.source.bookorbit.library.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class AchievementCatalogueDto(
    val categories: List<AchievementCategoryDto> = emptyList(),
    val totalEarned: Int = 0,
    val totalAvailable: Int = 0,
    val countingFrom: String? = null,
)

@Serializable
internal data class AchievementCategoryDto(
    val key: String,
    val label: String,
    val earnedCount: Int = 0,
    val totalCount: Int = 0,
    val achievements: List<AchievementItemDto> = emptyList(),
)

@Serializable
internal data class AchievementItemDto(
    val key: String,
    val groupKey: String? = null,
    val tier: Int? = null,
    val category: String = "",
    val name: String = "",
    val description: String = "",
    val iconName: String = "",
    val rarity: String = "common",
    val threshold: Int? = null,
    val hidden: Boolean = false,
    val sortOrder: Int = 0,
    val earned: Boolean = false,
    val awardedAt: String? = null,
    val contextBookId: Long? = null,
    val contextBookTitle: String? = null,
    val currentProgress: Int? = null,
)

@Serializable
internal data class AchievementHintsResponseDto(
    val hints: List<AchievementHintDto> = emptyList(),
)

@Serializable
internal data class AchievementHintDto(
    val key: String,
    val kind: String,
    val count: Int? = null,
    val bookIds: List<Long> = emptyList(),
    val bookTitles: List<String> = emptyList(),
    val values: Map<String, JsonElement> = emptyMap(),
)

@Serializable
internal data class AchievementCelebrationDto(
    val claimId: String,
    val expiresAt: String? = null,
    val achievement: AchievementItemDto,
)
