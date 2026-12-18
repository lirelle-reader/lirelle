package app.tfdn.lirelle.source.kavita.reading

import app.tfdn.lirelle.core.library.model.DownloadProgress
import io.ktor.client.statement.HttpResponse
import okio.BufferedSink

/** Extracts the first `.epub` entry from a zipped chapter [response] into [sink], reporting raw body progress. */
internal expect suspend fun copyZipFirstEpub(
    response: HttpResponse,
    total: Long?,
    sink: BufferedSink,
    onProgress: (DownloadProgress) -> Unit,
)
