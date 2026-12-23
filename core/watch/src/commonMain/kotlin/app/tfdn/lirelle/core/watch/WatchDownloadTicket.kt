package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.network.ApiError
import kotlin.time.Instant

/**
 * A scoped, time-limited download ticket issued by a server so a paired smartwatch can fetch audiobook files
 * and cover artwork directly over Wi-Fi/LTE without holding the user's primary session credentials.
 */
data class WatchDownloadTicket(
    val token: String,
    val expiresAt: Instant,
    val files: List<WatchTicketFile>,
    val coverPath: String?,
) {
    override fun toString(): String =
        "WatchDownloadTicket(token=<redacted>, expiresAt=$expiresAt, files=$files, coverPath=$coverPath)"
}

/** One audiobook file authorized by a [WatchDownloadTicket]. */
data class WatchTicketFile(
    val fileId: FileId,
    val format: String,
    val sizeBytes: Long,
    val downloadPath: String,
)

/**
 * A scoped, time-limited download ticket over EPUB3 media-overlay (read-along) narration audio tracks inside
 * a single EPUB file.
 */
data class WatchMediaOverlayTicket(
    val token: String,
    val expiresAt: Instant,
    val files: List<WatchOverlayTicketFile>,
    val coverPath: String?,
) {
    override fun toString(): String =
        "WatchMediaOverlayTicket(token=<redacted>, expiresAt=$expiresAt, files=$files, coverPath=$coverPath)"
}

/** One narration audio resource authorized by a [WatchMediaOverlayTicket]. */
data class WatchOverlayTicketFile(
    val href: String,
    val mediaType: String,
    val sizeBytes: Long,
    val downloadPath: String,
)

/** Outcome of asking a server source to mint a watch download ticket. */
sealed interface WatchTicketResult<out T> {
    data class Issued<T>(val ticket: T) : WatchTicketResult<T>

    /**
     * The server does not support watch-download tickets (e.g. non-BookOrbit source, older server without the
     * route, or attestation-locked upstream BookOrbit). Callers should fall back to phone-to-watch local relay.
     */
    data object Unavailable : WatchTicketResult<Nothing>

    /** The server refused download permission (e.g. account lacks `library_download`). */
    data object Forbidden : WatchTicketResult<Nothing>

    /** Transient network or server failure. */
    data class Error(val error: ApiError) : WatchTicketResult<Nothing>
}

/** Source-level capability for minting direct watch download tickets. */
interface WatchDownloadSource {
    suspend fun supportsWatchDownloads(): Boolean

    suspend fun issueAudiobookTicket(
        bookId: BookId,
        fileIds: List<FileId>,
    ): WatchTicketResult<WatchDownloadTicket>

    suspend fun issueMediaOverlayTicket(
        bookId: BookId,
        fileId: FileId,
        hrefs: List<String>,
    ): WatchTicketResult<WatchMediaOverlayTicket>
}

/** Default implementation for sources that do not mint direct watch download tickets. */
object UnsupportedWatchDownloadSource : WatchDownloadSource {
    override suspend fun supportsWatchDownloads(): Boolean = false

    override suspend fun issueAudiobookTicket(
        bookId: BookId,
        fileIds: List<FileId>,
    ): WatchTicketResult<WatchDownloadTicket> = WatchTicketResult.Unavailable

    override suspend fun issueMediaOverlayTicket(
        bookId: BookId,
        fileId: FileId,
        hrefs: List<String>,
    ): WatchTicketResult<WatchMediaOverlayTicket> = WatchTicketResult.Unavailable
}
