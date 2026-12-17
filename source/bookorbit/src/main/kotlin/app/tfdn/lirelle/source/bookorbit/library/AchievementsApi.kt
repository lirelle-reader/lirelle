package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.AchievementCatalogueDto
import app.tfdn.lirelle.source.bookorbit.library.dto.AchievementHintsResponseDto
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

internal interface AchievementsApi {

    @GET("achievements")
    suspend fun catalogue(
        @Header("Accept-Language") acceptLanguage: String,
    ): AchievementCatalogueDto

    @GET("achievements/hints")
    suspend fun hints(): AchievementHintsResponseDto

    @POST("achievements/celebrations/claim")
    suspend fun claimCelebration(
        @Header("Accept-Language") acceptLanguage: String,
    ): Response<ResponseBody>

    @POST("achievements/celebrations/{claimId}/acknowledge")
    suspend fun acknowledgeCelebration(
        @Path("claimId") claimId: String,
    ): Response<Unit>
}
