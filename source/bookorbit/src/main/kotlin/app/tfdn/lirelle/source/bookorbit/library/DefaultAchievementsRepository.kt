package app.tfdn.lirelle.source.bookorbit.library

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
import app.tfdn.lirelle.source.bookorbit.library.dto.AchievementCelebrationDto
import app.tfdn.lirelle.source.bookorbit.library.dto.AchievementHintDto
import app.tfdn.lirelle.source.bookorbit.library.dto.AchievementItemDto
import app.tfdn.lirelle.source.bookorbit.network.ApiProvider
import app.tfdn.lirelle.source.bookorbit.network.CallKind
import app.tfdn.lirelle.source.bookorbit.network.ErrorMapper
import app.tfdn.lirelle.source.bookorbit.network.ServerFeatures
import app.tfdn.lirelle.source.bookorbit.network.bookIdOf
import java.time.Instant
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.HttpException

internal class DefaultAchievementsRepository(
    private val api: ApiProvider<AchievementsApi>,
    private val errors: ErrorMapper,
    private val features: ServerFeatures,
    private val json: Json,
    private val serverUrl: () -> String?,
    private val acceptLanguage: () -> String = { Locale.getDefault().toLanguageTag() },
) : AchievementsRepository {

    @Volatile
    private var routeMissing: Boolean = false

    override val supported: Boolean
        get() = !routeMissing && serverUrl() != null

    override suspend fun catalogue(): ApiResult<AchievementCatalogue> {
        if (routeMissing) return ApiResult.Failure(ApiError.NotFound)
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        val result = errors.call(CallKind.Authenticated) {
            val dto = remote.catalogue(acceptLanguage())
            AchievementCatalogue(
                categories = dto.categories.map { cat ->
                    AchievementCategory(
                        key = cat.key,
                        label = cat.label,
                        earnedCount = cat.earnedCount,
                        totalCount = cat.totalCount,
                        achievements = cat.achievements.map { it.toModel() },
                    )
                },
                totalEarned = dto.totalEarned,
                totalAvailable = dto.totalAvailable,
                countingFrom = dto.countingFrom,
            )
        }
        if (result is ApiResult.Failure && result.error is ApiError.NotFound) {
            routeMissing = true
        }
        return result
    }

    override suspend fun hints(): ApiResult<List<AchievementHint>> {
        if (routeMissing) return ApiResult.Success(emptyList())
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        return errors.call(CallKind.Authenticated) {
            remote.hints().hints.map { it.toModel() }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    override suspend fun claimCelebration(): ApiResult<AchievementCelebration?> {
        if (routeMissing || !features.supportsAttestedRoutes()) return ApiResult.Success(null)
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        return errors.call(CallKind.Authenticated) {
            val response = remote.claimCelebration(acceptLanguage())
            if (!response.isSuccessful) {
                val ex = HttpException(response)
                if (errors.isAttestationRefused(ex)) {
                    features.markAttestedRoutesLocked()
                    return@call null
                }
                if (response.code() == HttpNotFound) {
                    routeMissing = true
                    return@call null
                }
                throw ex
            }
            val raw = response.body()?.string()?.trim().orEmpty()
            if (raw.isEmpty() || raw == "null") return@call null
            val dto = json.decodeFromString<AchievementCelebrationDto>(raw)
            AchievementCelebration(
                claimId = dto.claimId,
                achievement = dto.achievement.toModel(),
            )
        }
    }

    override suspend fun acknowledgeCelebration(claimId: String): ApiResult<Unit> {
        if (routeMissing || !features.supportsAttestedRoutes()) return ApiResult.Success(Unit)
        val remote = serverUrl()?.let(api::forServer) ?: return ApiResult.Failure(ApiError.SessionExpired)
        return errors.call(CallKind.Authenticated) {
            val response = remote.acknowledgeCelebration(claimId)
            if (!response.isSuccessful) {
                val ex = HttpException(response)
                if (errors.isAttestationRefused(ex)) {
                    features.markAttestedRoutesLocked()
                    return@call Unit
                }
                if (response.code() != HttpNotFound) throw ex
            }
        }
    }

    companion object {
        private const val HttpNotFound = 404
    }
}

private fun AchievementItemDto.toModel(): AchievementItem = AchievementItem(
    key = key,
    groupKey = groupKey,
    tier = tier,
    categoryKey = category,
    name = name,
    description = description,
    iconName = iconName,
    rarity = when (rarity.lowercase(Locale.ROOT)) {
        "rare" -> AchievementRarity.Rare
        "epic" -> AchievementRarity.Epic
        "legendary" -> AchievementRarity.Legendary
        else -> AchievementRarity.Common
    },
    threshold = threshold,
    hidden = hidden,
    sortOrder = sortOrder,
    earned = earned,
    awardedAt = awardedAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
    contextBookId = contextBookId?.let(::bookIdOf),
    contextBookTitle = contextBookTitle,
    currentProgress = currentProgress,
)

private fun AchievementHintDto.toModel(): AchievementHint {
    val books = bookIds.mapIndexed { idx, id ->
        AchievementHintBook(
            id = bookIdOf(id),
            title = bookTitles.getOrElse(idx) { "" },
        )
    }.filter { it.title.isNotBlank() }
    val scalarValues = values.mapNotNull { (k, v) ->
        (v as? JsonPrimitive)?.content?.let { k to it }
    }.toMap()
    return AchievementHint(
        key = key,
        kind = kind,
        count = count,
        books = books,
        values = scalarValues,
    )
}
