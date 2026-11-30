package app.tfdn.lirelle.source.komga.reading

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Streaming

/**
 * A Komga book's whole file, relative to the server's address, on a client with long-transfer patience. Needs the
 * account's `FILE_DOWNLOAD` role; Komga refuses (403) accounts without it.
 */
internal interface KomgaFileApi {
    @Streaming
    @GET("api/v1/books/{bookId}/file")
    suspend fun file(@Path("bookId") bookId: String): ResponseBody
}
