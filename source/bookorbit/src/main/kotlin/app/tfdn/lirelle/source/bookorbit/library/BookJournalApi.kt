package app.tfdn.lirelle.source.bookorbit.library

import app.tfdn.lirelle.source.bookorbit.library.dto.BookJournalEntryDto
import app.tfdn.lirelle.source.bookorbit.library.dto.CreateBookJournalEntryRequest
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** BookOrbit per-book reading journal routes. Paths are relative to `<server>/api/v1/`. */
internal interface BookJournalApi {
    @GET("books/{bookId}/journal")
    suspend fun list(
        @Path("bookId") bookId: Long,
        @Query("status") status: String? = null,
    ): List<BookJournalEntryDto>

    @POST("books/{bookId}/journal")
    suspend fun create(
        @Path("bookId") bookId: Long,
        @Body body: CreateBookJournalEntryRequest,
    ): BookJournalEntryDto

    @PATCH("books/{bookId}/journal/{clientId}")
    suspend fun update(
        @Path("bookId") bookId: Long,
        @Path("clientId") clientId: String,
        @Body body: JsonObject,
    ): BookJournalEntryDto

    @DELETE("books/{bookId}/journal/{clientId}")
    suspend fun trash(
        @Path("bookId") bookId: Long,
        @Path("clientId") clientId: String,
    )

    @POST("books/{bookId}/journal/{clientId}/restore")
    suspend fun restore(
        @Path("bookId") bookId: Long,
        @Path("clientId") clientId: String,
    ): BookJournalEntryDto

    @DELETE("books/{bookId}/journal/{clientId}/permanent")
    suspend fun purge(
        @Path("bookId") bookId: Long,
        @Path("clientId") clientId: String,
    )
}
