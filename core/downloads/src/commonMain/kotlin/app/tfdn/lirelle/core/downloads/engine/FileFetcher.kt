package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.model.DownloadFailure
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.PlannedFile
import app.tfdn.lirelle.core.ids.BookId
import app.tfdn.lirelle.core.network.ApiError

sealed interface FetchResult {
    data object Done : FetchResult

    /** The network: the same request can go on later. [receivedBytes] are those kept of the file. */
    data class Cut(val receivedBytes: Long, val error: ApiError) : FetchResult

    /** It will not work again as it is. */
    data class Refused(val failure: DownloadFailure) : FetchResult
}

/** Fetches one file of a book into its place. */
fun interface FileFetcher {
    /**
     * [FetchResult.Done] once the file is whole in its place. [onProgress] is told the bytes of the file on the
     * device as they come. A cancelled fetch keeps what it received.
     */
    suspend fun fetch(
        bookId: BookId,
        format: DownloadFormat,
        file: PlannedFile,
        onProgress: (receivedBytes: Long) -> Unit,
    ): FetchResult
}
