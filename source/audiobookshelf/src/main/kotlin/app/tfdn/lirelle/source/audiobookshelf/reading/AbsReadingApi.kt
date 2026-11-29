package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.source.audiobookshelf.reading.dto.AbsEbookWriteDto
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Streaming

/**
 * Audiobookshelf's routes for reading an ebook, relative to the server's address. The progress record is read with
 * [app.tfdn.lirelle.source.audiobookshelf.listening.AbsListeningApi.progress]. Every one exists from 2.26.
 */
internal interface AbsReadingApi {

    /** Writes the ebook's fields sent and no other: the last write wins whatever its date. Answers `OK`. */
    @PATCH("api/me/progress/{itemId}")
    suspend fun saveEbookProgress(@Path("itemId") itemId: String, @Body write: AbsEbookWriteDto)

    /**
     * The item's primary ebook, whole, as it comes: Retrofit holds none of it in memory. 404 for an item without
     * one, 403 for an item the account may not see; the download right does not guard it.
     */
    @Streaming
    @GET("api/items/{itemId}/ebook")
    suspend fun ebook(@Path("itemId") itemId: String): ResponseBody
}
