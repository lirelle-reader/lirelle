package app.tfdn.lirelle.source.audiobookshelf.listening

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.library.AudioBookmarkRepository
import app.tfdn.lirelle.core.library.model.AudioBookmark
import app.tfdn.lirelle.core.library.model.AudioChapter
import app.tfdn.lirelle.core.library.model.BookmarkCreateResult
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.source.audiobookshelf.library.AbsProfileServer
import app.tfdn.lirelle.source.audiobookshelf.library.NotFound
import app.tfdn.lirelle.source.audiobookshelf.library.absId
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsBookmarkDto
import app.tfdn.lirelle.source.audiobookshelf.listening.dto.AbsBookmarkWriteDto
import kotlin.time.Instant

private const val TitleMaxLength = 500
private const val MillisPerSecond = 1000L

/** Trimmed, cut to [max] without splitting a surrogate pair, trimmed again. */
private fun cut(text: String, max: Int): String {
    val cut = text.trim().take(max)
    return (if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut).trim()
}

/** The chapters a bookmark's place is looked up in. */
private class Chapters(private val list: List<AudioChapter>) {
    fun at(positionMs: Long): AudioChapter? = list.lastOrNull { positionMs >= it.startMs && positionMs < it.endMs }

    fun titleAt(positionMs: Long): String = at(positionMs)?.title?.trim().orEmpty()
}

/**
 * The account's bookmarks on Audiobookshelf, for the player (spec 2026-11-28-068, §7). The server keeps a bookmark
 * by its item and its exact time in seconds, with a title and no note (a note is never sent, and none comes back),
 * one per time: a second `POST` at a time renames the bookmark there. The app creates a bookmark where the user is
 * and sends it again until answered, so a [create] at the time of a stored bookmark with the same title is that
 * bookmark sent again (answered, nothing sent), and one with another title goes 1 ms further (and further while the
 * place is taken), so that the server does not rename the old one. The bookmark's id is its time as text
 * ([bookmarkId]). The app names a bookmark by its own id until the add is answered; the core's queue then moves the
 * bookmark's waiting edits and delete, and those still made under the app's id, to the time answered, so an edit or
 * a delete is always sent a time: any other id is not found.
 */
internal class AbsBookmarks(
    private val server: AbsProfileServer,
    private val manifests: AbsManifests,
) : AudioBookmarkRepository {

    override suspend fun list(bookId: BookId): ApiResult<List<AudioBookmark>> {
        val itemId = bookId.absId ?: return NotFound
        val chapters = chaptersOf(itemId)
        return server.call { remote ->
            remote.api.me().bookmarks.filter { it.libraryItemId == itemId }
                .map { it.toModel(bookId, chapters) }
                .sortedWith(AudioBookmark.PositionOrder)
        }
    }

    override suspend fun create(bookId: BookId, bookmark: AudioBookmark): ApiResult<BookmarkCreateResult> {
        val itemId = bookId.absId ?: return NotFound
        val chapters = chaptersOf(itemId)
        val title = cut(bookmark.title, TitleMaxLength).ifEmpty { chapters.titleAt(bookmark.positionMs) }
            .ifEmpty { clockText(bookmark.positionMs / MillisPerSecond) }
        return server.call { remote ->
            val stored = remote.api.me().bookmarks.filter { it.libraryItemId == itemId }
            val taken = stored.associateBy { it.time.millis() }
            var at = bookmark.positionMs
            while (true) {
                val there = taken[at] ?: break
                if (there.title == title) return@call created(bookId, there, chapters)
                at += 1
            }
            val answered = remote.api.createBookmark(itemId, AbsBookmarkWriteDto(at.seconds(), title))
            created(bookId, answered, chapters)
        }
    }

    private fun created(bookId: BookId, dto: AbsBookmarkDto, chapters: Chapters): BookmarkCreateResult =
        BookmarkCreateResult.Created(dto.toModel(bookId, chapters))

    /** The note is ignored: Audiobookshelf has none. */
    override suspend fun edit(bookId: BookId, id: String, title: String, note: String?): ApiResult<AudioBookmark> {
        val itemId = bookId.absId ?: return NotFound
        val time = id.toDoubleOrNull() ?: return NotFound
        val chapters = chaptersOf(itemId)
        val shown = cut(title, TitleMaxLength).ifEmpty { chapters.titleAt(time.millis()) }
            .ifEmpty { clockText(time.toLong()) }
        return server.call { remote ->
            remote.api.renameBookmark(itemId, AbsBookmarkWriteDto(time, shown)).toModel(bookId, chapters)
        }
    }

    override suspend fun delete(bookId: BookId, id: String): ApiResult<Unit> {
        val itemId = bookId.absId ?: return NotFound
        val time = id.toDoubleOrNull() ?: return NotFound
        return server.call { remote -> remote.api.deleteBookmark(itemId, bookmarkId(time)) }
    }

    /** The manifest's chapters of the book; none when it could not be read: a bookmark needs no chapter. */
    private suspend fun chaptersOf(itemId: String) = Chapters(
        server.orNull { remote -> manifests.current(remote, itemId)?.audio?.chapters }.orEmpty(),
    )

    private fun AbsBookmarkDto.toModel(bookId: BookId, chapters: Chapters): AudioBookmark {
        val positionMs = time.millis()
        return AudioBookmark(
            id = bookmarkId(time),
            bookId = bookId,
            positionMs = positionMs,
            chapterId = chapters.at(positionMs)?.id,
            title = title,
            note = null,
            createdAt = createdAt?.let(Instant::fromEpochMilliseconds),
            updatedAt = null,
        )
    }
}
