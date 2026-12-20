package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Path
import okio.buffer

/** Fetches [url] into [target]; when it cannot be, [target] stays as it was. */
internal fun OkHttpClient.fetchInto(url: String, target: Path, folders: DownloadFolders): Boolean =
    target.replaceWith(folders) { part ->
        val request = try {
            Request.Builder().url(url).build()
        } catch (_: IllegalArgumentException) {
            return@replaceWith false
        }
        newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                folders.fileSystem.sink(part).buffer().use { sink ->
                    sink.writeAll(response.body.source())
                }
            }
            response.isSuccessful
        }
    }

/** Adapts an [OkHttpClient] to [KeptImageFetcher] for keeping book covers beside downloads. */
internal fun OkHttpClient.asKeptImageFetcher(): KeptImageFetcher =
    KeptImageFetcher { url, target, folders -> fetchInto(url, target, folders) }

/** Keeps the image at [url] in [target], as [fetchInto]; a book that has no such image ([url] is null) keeps none. */
internal fun OkHttpClient.keepImage(url: String?, target: Path, folders: DownloadFolders) {
    if (url == null) folders.fileSystem.deleteQuietly(target) else fetchInto(url, target, folders)
}
