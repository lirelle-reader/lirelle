package app.tfdn.lirelle.source.audiobookshelf.reading

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Streaming

/**
 * Audiobookshelf's route of an item's ebook file, relative to the server's address. It goes through a client of its
 * own, the profile's with Audiobookshelf's patience for long transfers: a whole ebook can take longer to come than
 * an ordinary answer is waited for. Exists from 2.26.
 */
internal interface AbsEbookFileApi {

    /**
     * The item's primary ebook, whole, as it comes: Retrofit holds none of it in memory. 404 for an item without
     * one, 403 for an item the account may not see; the download right does not guard it.
     */
    @Streaming
    @GET("api/items/{itemId}/ebook")
    suspend fun ebook(@Path("itemId") itemId: String): ResponseBody
}
