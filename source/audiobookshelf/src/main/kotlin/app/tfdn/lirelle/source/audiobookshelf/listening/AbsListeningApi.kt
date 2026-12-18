package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsBookmarkDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsBookmarkWriteDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsItemIdsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsItemsByIdDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsListeningStatsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsLocalResultsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsLocalSessionsDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsProgressWriteDto
import app.tfdn.lirelle.source.audiobookshelf.network.absUrl
import app.tfdn.lirelle.source.audiobookshelf.network.bodyOrThrow
import app.tfdn.lirelle.source.audiobookshelf.network.ensureSuccess
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType

/**
 * Audiobookshelf's routes for listening, relative to the server's address: the account's progress in one book, the
 * sittings sent as local sessions, the statistics, the server's bookmarks and books asked by ids. Every one exists
 * from 2.26 (spec §9). A route that answers nothing the app reads returns nothing: no body is read, and a status
 * that is not 2xx throws [app.tfdn.lirelle.source.audiobookshelf.network.AbsHttpException].
 */
internal interface AbsListeningApi {

    /** The record of one book; 404 when the account has none yet (never an empty record). */
    suspend fun progress(itemId: String): HttpResponse

    /** Writes the fields sent and no other: the last write wins whatever its date. Answers `OK`, no record. */
    suspend fun saveProgress(itemId: String, write: AbsProgressWriteDto)

    suspend fun localSessions(sessions: AbsLocalSessionsDto): AbsLocalResultsDto

    suspend fun listeningStats(): AbsListeningStatsDto

    /** Whole items by their ids; an id the account may not see, or that is not there, is left out. */
    suspend fun items(ids: AbsItemIdsDto): AbsItemsByIdDto

    suspend fun createBookmark(itemId: String, bookmark: AbsBookmarkWriteDto): AbsBookmarkDto

    /** Renames the bookmark at that time and answers it (both versions); 404 when there is none. */
    suspend fun renameBookmark(itemId: String, bookmark: AbsBookmarkWriteDto): AbsBookmarkDto

    suspend fun deleteBookmark(itemId: String, time: String)
}

internal class KtorAbsListeningApi(
    private val client: HttpClient,
    private val serverUrl: String,
) : AbsListeningApi {

    override suspend fun progress(itemId: String): HttpResponse =
        client.get(absUrl(serverUrl, "api", "me", "progress", itemId))

    override suspend fun saveProgress(itemId: String, write: AbsProgressWriteDto) {
        client.patch(absUrl(serverUrl, "api", "me", "progress", itemId)) {
            contentType(ContentType.Application.Json)
            setBody(write)
        }.ensureSuccess()
    }

    override suspend fun localSessions(sessions: AbsLocalSessionsDto): AbsLocalResultsDto =
        client.post(absUrl(serverUrl, "api", "session", "local-all")) {
            contentType(ContentType.Application.Json)
            setBody(sessions)
        }.bodyOrThrow()

    override suspend fun listeningStats(): AbsListeningStatsDto =
        client.get(absUrl(serverUrl, "api", "me", "listening-stats")).bodyOrThrow()

    override suspend fun items(ids: AbsItemIdsDto): AbsItemsByIdDto =
        client.post(absUrl(serverUrl, "api", "items", "batch", "get")) {
            contentType(ContentType.Application.Json)
            setBody(ids)
        }.bodyOrThrow()

    override suspend fun createBookmark(itemId: String, bookmark: AbsBookmarkWriteDto): AbsBookmarkDto =
        client.post(absUrl(serverUrl, "api", "me", "item", itemId, "bookmark")) {
            contentType(ContentType.Application.Json)
            setBody(bookmark)
        }.bodyOrThrow()

    override suspend fun renameBookmark(itemId: String, bookmark: AbsBookmarkWriteDto): AbsBookmarkDto =
        client.patch(absUrl(serverUrl, "api", "me", "item", itemId, "bookmark")) {
            contentType(ContentType.Application.Json)
            setBody(bookmark)
        }.bodyOrThrow()

    override suspend fun deleteBookmark(itemId: String, time: String) {
        client.delete(absUrl(serverUrl, "api", "me", "item", itemId, "bookmark", time)).ensureSuccess()
    }
}
