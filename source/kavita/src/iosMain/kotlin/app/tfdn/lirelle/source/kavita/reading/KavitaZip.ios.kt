package app.tfdn.lirelle.source.kavita.reading

import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import io.ktor.client.statement.HttpResponse
import okio.BufferedSink

internal actual suspend fun copyZipFirstEpub(
    response: HttpResponse,
    total: Long?,
    sink: BufferedSink,
    onProgress: (DownloadProgress) -> Unit,
): Unit = throw ApiErrorException(ApiError.Unexpected)
