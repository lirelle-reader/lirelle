package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.audio.narration.ReadAlongMap
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.AudioManifest
import app.tfdn.lirelle.core.library.model.BookDetail
import kotlin.time.Instant
import okio.Path

internal const val DetailName = "detail.json"
internal const val ManifestName = "manifest.json"
internal const val MapName = "map.gz"

/** Where the server said the user was in the book, the last time the page was loaded with a network. */
data class KeptReading(val percent: Int, val readAt: Instant?)

/** What a downloaded book needs without the server. */
interface KeptBookData {
    /**
     * Keeps the book's page (`detail.json`), its cover image, and the audiobook's own cover when the book has
     * one. A cover that cannot be fetched is only not replaced. Without [readingPercent] and [readAt], the reading
     * kept before stays. The files of a page that names those the device keeps whole are not replaced by those of
     * one that does not.
     */
    suspend fun keep(
        detail: BookDetail,
        readingPercent: Int? = null,
        readAt: Instant? = null,
        replaceReading: Boolean = false,
    )

    suspend fun detail(bookId: BookId): BookDetail?

    /** Null when no percent was ever given with the detail. */
    suspend fun reading(bookId: BookId): KeptReading?

    /** The kept cover image, whatever its format; null when there is none. */
    fun coverFile(bookId: BookId): Path?

    /**
     * The kept image of the audiobook's own cover, for a book that has one beside its cover; null when there is
     * none.
     */
    fun audioCoverFile(bookId: BookId): Path? = null

    suspend fun keepManifest(manifest: AudioManifest)

    suspend fun manifest(bookId: BookId): AudioManifest?

    /**
     * Keeps the download's own copy of the read-along map, which the device's maps, few and the least used out,
     * cannot drop. False when the map cannot be had or written.
     */
    suspend fun keepMap(bookId: BookId, fileId: FileId, version: String?): Boolean

    suspend fun map(bookId: BookId, fileId: FileId): ReadAlongMap?

    /**
     * Removes what only [format] needs: the audiobook's manifest, the narration's map. The page and its covers go
     * with the book: null removes everything kept of it.
     */
    suspend fun remove(bookId: BookId, format: DownloadFormat?)
}
