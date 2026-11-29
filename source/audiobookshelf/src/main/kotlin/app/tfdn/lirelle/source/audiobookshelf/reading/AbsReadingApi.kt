package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.source.audiobookshelf.reading.dto.AbsEbookWriteDto
import retrofit2.http.Body
import retrofit2.http.PATCH
import retrofit2.http.Path

/**
 * Audiobookshelf's routes for reading an ebook, relative to the server's address. The progress record is read with
 * [app.tfdn.lirelle.source.audiobookshelf.listening.AbsListeningApi.progress]; the ebook's file is fetched with
 * [AbsEbookFileApi], on a client of its own. Every one exists from 2.26.
 */
internal interface AbsReadingApi {

    /** Writes the ebook's fields sent and no other: the last write wins whatever its date. Answers `OK`. */
    @PATCH("api/me/progress/{itemId}")
    suspend fun saveEbookProgress(@Path("itemId") itemId: String, @Body write: AbsEbookWriteDto)
}
