package app.tfdn.lirelle.core.downloads.offline

import app.tfdn.lirelle.core.downloads.store.DownloadFolders
import app.tfdn.lirelle.core.downloads.store.deleteQuietly
import okio.Path

/** Fetches a cover or thumbnail image into a kept file beside a book's download. */
fun interface KeptImageFetcher {
    /** Fetches [url] into [target]; when it cannot be, [target] stays as it was. */
    suspend fun fetchInto(url: String, target: Path, folders: DownloadFolders): Boolean
}

/** Keeps the image at [url] in [target], as [KeptImageFetcher.fetchInto]; a book with no image keeps none. */
internal suspend fun KeptImageFetcher.keepImage(url: String?, target: Path, folders: DownloadFolders) {
    if (url == null) folders.fileSystem.deleteQuietly(target) else fetchInto(url, target, folders)
}
