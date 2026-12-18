package app.tfdn.lirelle.core.library

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.network.ApiResult
import java.io.OutputStream
import okio.buffer
import okio.sink

/** JVM/Android convenience overload adapting an [OutputStream] to Okio [okio.BufferedSink]. */
suspend fun ReaderRepository.download(
    fileId: FileId,
    audioless: Boolean,
    sink: OutputStream,
    onProgress: (DownloadProgress) -> Unit,
): ApiResult<Unit> {
    val buffered = sink.sink().buffer()
    return download(fileId, audioless, buffered, onProgress).also {
        if (it is ApiResult.Success) buffered.flush()
    }
}
