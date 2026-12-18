package app.tfdn.lirelle.core.testing

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.AchievementsRepository
import app.tfdn.lirelle.core.library.model.AchievementCatalogue
import app.tfdn.lirelle.core.library.model.AchievementCategory
import app.tfdn.lirelle.core.library.model.AchievementCelebration
import app.tfdn.lirelle.core.library.model.AchievementHint
import app.tfdn.lirelle.core.library.model.AchievementHintBook
import app.tfdn.lirelle.core.library.model.AchievementItem
import app.tfdn.lirelle.core.library.model.AchievementRarity
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import kotlin.time.Instant

/** In-memory [AchievementsRepository] for unit and Compose UI tests. */
class FakeAchievementsRepository(
    override var supported: Boolean = true,
) : AchievementsRepository {

    var catalogueValue: AchievementCatalogue = sampleCatalogue()
    var hintsValue: List<AchievementHint> = sampleHints()
    var nextError: ApiError? = null
    val pendingCelebrations = ArrayDeque<AchievementCelebration>()
    val acknowledgedIds = mutableListOf<String>()

    override suspend fun catalogue(): ApiResult<AchievementCatalogue> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(catalogueValue)
    }

    override suspend fun hints(): ApiResult<List<AchievementHint>> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(hintsValue)
    }

    override suspend fun claimCelebration(): ApiResult<AchievementCelebration?> {
        nextError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(pendingCelebrations.removeFirstOrNull())
    }

    override suspend fun acknowledgeCelebration(claimId: String): ApiResult<Unit> {
        acknowledgedIds += claimId
        return ApiResult.Success(Unit)
    }

    companion object {
        private val SampleAwardedAt = Instant.parse("2026-08-24T09:09:21Z")

        fun sampleCatalogue(): AchievementCatalogue = AchievementCatalogue(
            categories = listOf(readingCategory(), libraryCategory()),
            totalEarned = 2,
            totalAvailable = 5,
        )

        private fun readingCategory() = AchievementCategory(
            key = "reading",
            label = "Lecture",
            earnedCount = 2,
            totalCount = 3,
            achievements = listOf(
                sampleItem(
                    key = "pages_read_1",
                    groupKey = "pages_read",
                    tier = 1,
                    categoryKey = "reading",
                    name = "Page Turner",
                    description = "Read 1,000 pages",
                    iconName = "file-text",
                    rarity = AchievementRarity.Common,
                    threshold = 1_000,
                    sortOrder = 1,
                    earned = true,
                    contextBookId = BookId("book-mars"),
                    contextBookTitle = "Colony One Mars",
                ),
                sampleItem(
                    key = "pages_read_2",
                    groupKey = "pages_read",
                    tier = 2,
                    categoryKey = "reading",
                    name = "Tome Tactician",
                    description = "Read 25,000 pages",
                    iconName = "file-text",
                    rarity = AchievementRarity.Epic,
                    threshold = 25_000,
                    sortOrder = 2,
                    earned = false,
                    currentProgress = 5_405,
                ),
                sampleItem(
                    key = "books_finished_1",
                    categoryKey = "reading",
                    name = "Ink Initiate",
                    description = "Finish your first book",
                    iconName = "book-open",
                    rarity = AchievementRarity.Common,
                    threshold = 1,
                    sortOrder = 3,
                    earned = true,
                    contextBookId = BookId("book-mars"),
                    contextBookTitle = "Colony One Mars",
                ),
            ),
        )

        private fun libraryCategory() = AchievementCategory(
            key = "library",
            label = "Bibliothèque",
            earnedCount = 0,
            totalCount = 2,
            achievements = listOf(
                sampleItem(
                    key = "critic_3",
                    groupKey = "critic",
                    tier = 3,
                    categoryKey = "library",
                    name = "Critic",
                    description = "Rate 25 finished books",
                    iconName = "star",
                    rarity = AchievementRarity.Rare,
                    threshold = 25,
                    sortOrder = 1,
                    earned = false,
                    currentProgress = 14,
                ),
                sampleItem(
                    key = "tough_crowd",
                    categoryKey = "library",
                    name = "Secret Achievement",
                    description = "Keep reading to reveal this achievement.",
                    iconName = "lock",
                    rarity = AchievementRarity.Common,
                    hidden = true,
                    sortOrder = 2,
                    earned = false,
                ),
            ),
        )

        @Suppress("LongParameterList")
        private fun sampleItem(
            key: String,
            categoryKey: String,
            name: String,
            description: String,
            iconName: String,
            rarity: AchievementRarity,
            sortOrder: Int,
            earned: Boolean,
            groupKey: String? = null,
            tier: Int? = null,
            threshold: Int? = null,
            hidden: Boolean = false,
            contextBookId: BookId? = null,
            contextBookTitle: String? = null,
            currentProgress: Int? = null,
        ) = AchievementItem(
            key = key,
            groupKey = groupKey,
            tier = tier,
            categoryKey = categoryKey,
            name = name,
            description = description,
            iconName = iconName,
            rarity = rarity,
            threshold = threshold,
            hidden = hidden,
            sortOrder = sortOrder,
            earned = earned,
            awardedAt = if (earned) SampleAwardedAt else null,
            contextBookId = contextBookId,
            contextBookTitle = contextBookTitle,
            currentProgress = currentProgress,
        )

        fun sampleHints(): List<AchievementHint> = listOf(
            AchievementHint(
                key = "critic_3",
                kind = "unrated_finished",
                count = 29,
                books = listOf(
                    AchievementHintBook(BookId("book-wind"), "Le Nom du vent"),
                    AchievementHintBook(BookId("book-wise"), "La Peur du sage"),
                ),
            ),
        )

        fun sampleCelebration(): AchievementCelebration = AchievementCelebration(
            claimId = "claim-1",
            achievement = sampleCatalogue().categories.first().achievements.first(),
        )
    }
}
