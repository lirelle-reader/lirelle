package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.ids.MarkId
import app.tfdn.lirelle.core.library.MarksRepository
import app.tfdn.lirelle.core.library.ReadAlongRepository
import app.tfdn.lirelle.core.library.model.NewHighlight
import app.tfdn.lirelle.core.library.model.ReadAlongPlaylist
import app.tfdn.lirelle.core.library.model.ServerBookmark
import app.tfdn.lirelle.core.library.model.ServerHighlight
import app.tfdn.lirelle.core.library.model.SpineEntry
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult

/** Nothing of that id: what a library that shows nothing answers to what is asked by its id. */
internal val NotFound = ApiResult.Failure(ApiError.NotFound)

/** A list that is there and empty. */
internal fun <T> none(): ApiResult<List<T>> = ApiResult.Success(emptyList())

/**
 * An Audiobookshelf profile's marks: Audiobookshelf keeps no bookmark, highlight nor note of an ebook (study §9), so
 * none is kept and none is made.
 */
internal class EmptyAbsMarks : MarksRepository {
    override suspend fun bookmarks(bookId: BookId, fileId: FileId): ApiResult<List<ServerBookmark>> = none()

    override suspend fun addBookmark(
        bookId: BookId,
        fileId: FileId,
        cfi: String,
        title: String,
    ): ApiResult<ServerBookmark> = NotFound

    override suspend fun deleteBookmark(bookId: BookId, id: MarkId): ApiResult<Unit> = NotFound

    override suspend fun highlights(bookId: BookId, fileId: FileId): ApiResult<List<ServerHighlight>> = none()

    override suspend fun addHighlight(bookId: BookId, highlight: NewHighlight): ApiResult<ServerHighlight> = NotFound

    override suspend fun changeHighlight(
        bookId: BookId,
        id: MarkId,
        color: String?,
        note: String?,
        clearNote: Boolean,
    ): ApiResult<ServerHighlight> = NotFound

    override suspend fun deleteHighlight(bookId: BookId, id: MarkId): ApiResult<Unit> = NotFound

    override suspend fun restoreHighlight(id: MarkId): ApiResult<Unit> = NotFound
}

/** Audiobookshelf has no narration aligned with a book's text: no read-along, for good. */
internal class EmptyAbsReadAlong : ReadAlongRepository {
    override suspend fun playlist(bookId: BookId, fileId: FileId): ApiResult<ReadAlongPlaylist> = NotFound

    override suspend fun spine(bookId: BookId, fileId: FileId): ApiResult<List<SpineEntry>> = none()

    override fun trackUrl(bookId: BookId, fileId: FileId, audioHref: String): String? = null
}
