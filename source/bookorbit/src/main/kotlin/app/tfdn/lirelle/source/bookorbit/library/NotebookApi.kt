package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.AnnotationColorNamesDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookBooksResponseDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookEntriesResponseDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookOnThisDayResponseDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookOverviewDto
import app.tfdn.lirelle.source.bookorbit.library.dto.NotebookReviewResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Query

internal interface NotebookApi {
    @GET("api/v1/notebook/overview")
    @Suppress("LongParameterList")
    suspend fun overview(
        @Query("starred") starred: Boolean? = null,
        @Query("colors") colors: String? = null,
        @Query("hasNote") hasNote: Boolean? = null,
        @Query("bookId") bookId: Long? = null,
        @Query("q") q: String? = null,
    ): Response<NotebookOverviewDto>

    @GET("api/v1/notebook/entries")
    @Suppress("LongParameterList")
    suspend fun entries(
        @Query("kinds") kinds: String? = null,
        @Query("starred") starred: Boolean? = null,
        @Query("colors") colors: String? = null,
        @Query("hasNote") hasNote: Boolean? = null,
        @Query("bookId") bookId: Long? = null,
        @Query("q") q: String? = null,
        @Query("sort") sort: String? = null,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): Response<NotebookEntriesResponseDto>

    @GET("api/v1/notebook/books")
    suspend fun books(
        @Query("q") q: String? = null,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): Response<NotebookBooksResponseDto>

    @GET("api/v1/notebook/review")
    @Suppress("LongParameterList")
    suspend fun review(
        @Query("date") date: String? = null,
        @Query("seed") seed: Int? = null,
        @Query("starred") starred: Boolean? = null,
        @Query("colors") colors: String? = null,
        @Query("hasNote") hasNote: Boolean? = null,
        @Query("bookId") bookId: Long? = null,
        @Query("q") q: String? = null,
    ): Response<NotebookReviewResponseDto>

    @GET("api/v1/notebook/on-this-day")
    suspend fun onThisDay(
        @Query("date") date: String,
        @Query("tz") timeZone: String,
    ): Response<NotebookOnThisDayResponseDto>

    @GET("api/v1/user-preferences/annotation-colors")
    suspend fun annotationColorNames(): Response<AnnotationColorNamesDto>

    @PUT("api/v1/user-preferences/annotation-colors")
    suspend fun saveAnnotationColorNames(@Body body: AnnotationColorNamesDto): Response<Unit>
}
