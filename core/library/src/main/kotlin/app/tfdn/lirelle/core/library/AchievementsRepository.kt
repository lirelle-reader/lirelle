package app.tfdn.lirelle.core.library

import app.tfdn.lirelle.core.library.model.AchievementCatalogue
import app.tfdn.lirelle.core.library.model.AchievementCelebration
import app.tfdn.lirelle.core.library.model.AchievementHint
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult

/** Server-agnostic contract for reading achievements, actionable hints, and unlock celebrations. */
interface AchievementsRepository {
    /** Whether the current source supports reading achievements. */
    val supported: Boolean

    /** Fetches the full achievement catalogue localized for the device language. */
    suspend fun catalogue(): ApiResult<AchievementCatalogue>

    /** Fetches actionable hints for unearned achievements (best-effort; empty list if unavailable). */
    suspend fun hints(): ApiResult<List<AchievementHint>>

    /** Claims the next pending celebration, or `Success(null)` when none is queued or celebrations are locked. */
    suspend fun claimCelebration(): ApiResult<AchievementCelebration?>

    /** Acknowledges a claimed celebration so it is not shown again. */
    suspend fun acknowledgeCelebration(claimId: String): ApiResult<Unit>
}

/** Default no-op implementation for sources without achievements (Komga, Kavita, Audiobookshelf). */
object NoOpAchievementsRepository : AchievementsRepository {
    override val supported: Boolean = false

    override suspend fun catalogue(): ApiResult<AchievementCatalogue> = ApiResult.Failure(ApiError.NotFound)

    override suspend fun hints(): ApiResult<List<AchievementHint>> = ApiResult.Success(emptyList())

    override suspend fun claimCelebration(): ApiResult<AchievementCelebration?> = ApiResult.Success(null)

    override suspend fun acknowledgeCelebration(claimId: String): ApiResult<Unit> = ApiResult.Success(Unit)
}
