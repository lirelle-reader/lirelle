package app.tfdn.lirelle.source.kavita.reading

import app.tfdn.lirelle.core.library.model.DownloadProgress
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.source.kavita.network.copyBlocks
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.BufferedSink

internal actual suspend fun copyZipFirstEpub(
    response: HttpResponse,
    total: Long?,
    sink: BufferedSink,
    onProgress: (DownloadProgress) -> Unit,
) {
    var read = 0L
    withContext(Dispatchers.IO) {
        val stream = response.bodyAsChannel().toInputStream(coroutineContext[Job])
        val counted = object : FilterInputStream(stream) {
            override fun read(): Int = super.read().also { if (it >= 0) count(1) }

            override fun read(block: ByteArray, offset: Int, length: Int): Int =
                super.read(block, offset, length).also { if (it > 0) count(it.toLong()) }

            private fun count(bytes: Long) {
                read += bytes
                onProgress(DownloadProgress(read, total))
            }
        }
        copyFirstEpub(counted, sink.outputStream())
    }
}

/** The first entry of the zip in [source] that is an EPUB, into [sink]; unexpected when there is none. */
private suspend fun copyFirstEpub(source: InputStream, sink: OutputStream) {
    val zip = ZipInputStream(source)
    while (true) {
        currentCoroutineContext().ensureActive()
        val entry = zip.nextEntry ?: throw ApiErrorException(ApiError.Unexpected)
        if (!entry.isDirectory && entry.name.endsWith(".epub", ignoreCase = true)) {
            copyBlocks(zip, sink)
            return
        }
    }
}
