package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsBookmarkDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsBookmarkWriteDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsItemIdsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsItemsByIdDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsListeningStatsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsLocalResultsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsLocalSessionsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsProgressWriteDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * Audiobookshelf's routes for listening, relative to the server's address: the account's progress in one book, the
 * sittings sent as local sessions, the statistics, the server's bookmarks and books asked by ids. Every one exists
 * from 2.26 (spec §9). A route that answers nothing the app reads returns nothing: Retrofit reads no body, and
 * throws on a status that is not 2xx.
 */
internal interface AbsListeningApi {

    /** The record of one book; 404 when the account has none yet (never an empty record). */
    @GET("api/me/progress/{itemId}")
    suspend fun progress(@Path("itemId") itemId: String): Response<AbsMediaProgressDto>

    /** Writes the fields sent and no other: the last write wins whatever its date. Answers `OK`, no record. */
    @PATCH("api/me/progress/{itemId}")
    suspend fun saveProgress(@Path("itemId") itemId: String, @Body write: AbsProgressWriteDto)

    @POST("api/session/local-all")
    suspend fun localSessions(@Body sessions: AbsLocalSessionsDto): AbsLocalResultsDto

    @GET("api/me/listening-stats")
    suspend fun listeningStats(): AbsListeningStatsDto

    /** Whole items by their ids; an id the account may not see, or that is not there, is left out. */
    @POST("api/items/batch/get")
    suspend fun items(@Body ids: AbsItemIdsDto): AbsItemsByIdDto

    @POST("api/me/item/{itemId}/bookmark")
    suspend fun createBookmark(@Path("itemId") itemId: String, @Body bookmark: AbsBookmarkWriteDto): AbsBookmarkDto

    /** Renames the bookmark at that time and answers it (both versions); 404 when there is none. */
    @PATCH("api/me/item/{itemId}/bookmark")
    suspend fun renameBookmark(@Path("itemId") itemId: String, @Body bookmark: AbsBookmarkWriteDto): AbsBookmarkDto

    @DELETE("api/me/item/{itemId}/bookmark/{time}")
    suspend fun deleteBookmark(@Path("itemId") itemId: String, @Path("time") time: String)
}
