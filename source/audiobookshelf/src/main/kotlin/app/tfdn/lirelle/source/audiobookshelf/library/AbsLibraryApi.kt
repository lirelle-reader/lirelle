package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsAuthorDetailDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsAuthorsDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsCollectionDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsCollectionsPageDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsFilterDataAnswerDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsInProgressDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemsPageDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsLibrariesDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMeDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsPlaylistDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsPlaylistsDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsSearchDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsSeriesDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsSeriesPageDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsShelfDto
import app.tfdn.lirelle.source.audiobookshelf.listening.AbsListeningApi
import app.tfdn.lirelle.source.audiobookshelf.listening.KtorAbsListeningApi
import app.tfdn.lirelle.source.audiobookshelf.network.absUrl
import app.tfdn.lirelle.source.audiobookshelf.network.bodyOrThrow
import app.tfdn.lirelle.source.audiobookshelf.reading.AbsReadingApi
import app.tfdn.lirelle.source.audiobookshelf.reading.KtorAbsReadingApi
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter

/** Binds the profile's Ktor [client] to the server address currently held by the profile session. */
internal class AbsLibraryClient(private val client: HttpClient) {
    fun forServer(serverUrl: String): AbsLibraryApi = AbsLibraryApi(client, serverUrl)
}

/**
 * Audiobookshelf's routes the library reads, relative to the server's address. A list is asked by page, the first
 * being 0, and says its total in its answer; `limit=0` asks for a whole list of items or collections, never of
 * series (the server answers none). Home's shelves, the search and the genres are in [AbsBrowseApi], what listening
 * reads and writes in [AbsListeningApi], what reading writes in [AbsReadingApi], which it implements.
 */
internal class AbsLibraryApi(
    private val client: HttpClient,
    private val serverUrl: String,
) : AbsBrowseApi by KtorAbsBrowseApi(client, serverUrl),
    AbsListeningApi by KtorAbsListeningApi(client, serverUrl),
    AbsReadingApi by KtorAbsReadingApi(client, serverUrl) {

    suspend fun libraries(): AbsLibrariesDto =
        client.get(absUrl(serverUrl, "api", "libraries")).bodyOrThrow()

    /** A page of a library's items, by [sort] (`addedAt`, `media.metadata.title`…), [desc] 1 for descending. */
    suspend fun items(
        libraryId: String,
        limit: Int,
        page: Int,
        sort: String,
        desc: Int,
    ): AbsItemsPageDto = client.get(absUrl(serverUrl, "api", "libraries", libraryId, "items")) {
        parameter("limit", limit)
        parameter("page", page)
        parameter("sort", sort)
        parameter("desc", desc)
    }.bodyOrThrow()

    /**
     * A page of a library's items of one group, [filter] `genres.<base64>`, `series.<base64>` or `authors.<base64>`,
     * in the [order] given, if any: `sort` (`sequence` for a series) and `desc` (1 for descending), as
     * [AbsBookSorts.serverOrder] says them. The filter goes as it is given and Ktor percent-encodes it: a `+` of the
     * base64 is sent `%2B`, which the server would otherwise read as a space.
     */
    suspend fun groupItems(
        libraryId: String,
        filter: String,
        limit: Int,
        page: Int,
        order: Map<String, String> = emptyMap(),
    ): AbsItemsPageDto = client.get(absUrl(serverUrl, "api", "libraries", libraryId, "items")) {
        parameter("filter", filter)
        parameter("limit", limit)
        parameter("page", page)
        order.forEach { (key, value) -> parameter(key, value) }
    }.bodyOrThrow()

    /** A whole item, its authors and series linked. 403 for an item the account may not see. */
    suspend fun item(itemId: String, expanded: Int = 1): AbsItemDto =
        client.get(absUrl(serverUrl, "api", "items", itemId)) {
            parameter("expanded", expanded)
        }.bodyOrThrow()

    /** The account's progress, all of it, with the rest of the account. */
    suspend fun me(): AbsMeDto =
        client.get(absUrl(serverUrl, "api", "me")).bodyOrThrow()

    /** A page of a library's series; [limit] never 0. */
    suspend fun series(
        libraryId: String,
        limit: Int,
        page: Int,
        sort: String = "name",
    ): AbsSeriesPageDto = client.get(absUrl(serverUrl, "api", "libraries", libraryId, "series")) {
        parameter("limit", limit)
        parameter("page", page)
        parameter("sort", sort)
    }.bodyOrThrow()

    suspend fun oneSeries(seriesId: String): AbsSeriesDto =
        client.get(absUrl(serverUrl, "api", "series", seriesId)).bodyOrThrow()

    suspend fun authors(libraryId: String): AbsAuthorsDto =
        client.get(absUrl(serverUrl, "api", "libraries", libraryId, "authors")).bodyOrThrow()

    suspend fun author(
        authorId: String,
        include: String = "items,series",
    ): AbsAuthorDetailDto = client.get(absUrl(serverUrl, "api", "authors", authorId)) {
        parameter("include", include)
    }.bodyOrThrow()
}

/** Audiobookshelf's routes for Home's rows, the search, the genres, the collections and the playlists. */
internal interface AbsBrowseApi {

    /** The items the account has started, of every library, the latest first. */
    suspend fun itemsInProgress(limit: Int): AbsInProgressDto

    suspend fun personalized(libraryId: String, limit: Int): List<AbsShelfDto>

    /** A library's search; [query] never empty (the server answers 400). */
    suspend fun search(
        libraryId: String,
        query: String,
        limit: Int,
    ): AbsSearchDto

    suspend fun filterData(
        libraryId: String,
        include: String = "filterdata",
    ): AbsFilterDataAnswerDto

    suspend fun collections(
        libraryId: String,
        limit: Int = 0,
    ): AbsCollectionsPageDto

    suspend fun collection(collectionId: String): AbsCollectionDto

    suspend fun playlists(): AbsPlaylistsDto

    suspend fun playlist(playlistId: String): AbsPlaylistDto
}

private class KtorAbsBrowseApi(
    private val client: HttpClient,
    private val serverUrl: String,
) : AbsBrowseApi {

    override suspend fun itemsInProgress(limit: Int): AbsInProgressDto =
        client.get(absUrl(serverUrl, "api", "me", "items-in-progress")) {
            parameter("limit", limit)
        }.bodyOrThrow()

    override suspend fun personalized(libraryId: String, limit: Int): List<AbsShelfDto> =
        client.get(absUrl(serverUrl, "api", "libraries", libraryId, "personalized")) {
            parameter("limit", limit)
        }.bodyOrThrow()

    override suspend fun search(
        libraryId: String,
        query: String,
        limit: Int,
    ): AbsSearchDto = client.get(absUrl(serverUrl, "api", "libraries", libraryId, "search")) {
        parameter("q", query)
        parameter("limit", limit)
    }.bodyOrThrow()

    override suspend fun filterData(
        libraryId: String,
        include: String,
    ): AbsFilterDataAnswerDto = client.get(absUrl(serverUrl, "api", "libraries", libraryId)) {
        parameter("include", include)
    }.bodyOrThrow()

    override suspend fun collections(libraryId: String, limit: Int): AbsCollectionsPageDto =
        client.get(absUrl(serverUrl, "api", "libraries", libraryId, "collections")) {
            parameter("limit", limit)
        }.bodyOrThrow()

    override suspend fun collection(collectionId: String): AbsCollectionDto =
        client.get(absUrl(serverUrl, "api", "collections", collectionId)).bodyOrThrow()

    override suspend fun playlists(): AbsPlaylistsDto =
        client.get(absUrl(serverUrl, "api", "playlists")).bodyOrThrow()

    override suspend fun playlist(playlistId: String): AbsPlaylistDto =
        client.get(absUrl(serverUrl, "api", "playlists", playlistId)).bodyOrThrow()
}
