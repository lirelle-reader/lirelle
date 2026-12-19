package app.tfdn.lirelle.feature.reader.web

import android.content.res.AssetManager
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection

/** The only host the reader's web view may talk to; nothing behind it is on the network. */
internal const val ReaderHost = WebViewAssetLoader.DEFAULT_DOMAIN

internal const val ReaderOrigin = "https://$ReaderHost"

internal const val ReaderPageUrl = "$ReaderOrigin/reader/index.html"

/** A 200 of the reader's origin. [encoding] is null for what declares its own or has none. */
internal fun served(mediaType: String, encoding: String?, data: InputStream) =
    WebResourceResponse(mediaType, encoding, HttpURLConnection.HTTP_OK, "OK", SecurityHeaders, data)

/** For what the reader's origin does not have: said outright, so that the page's `fetch` sees a plain failure. */
internal fun notFound() = empty(HttpURLConnection.HTTP_NOT_FOUND, "Not Found")

/** For everything that is not the reader's origin. */
internal fun refused() = empty(HttpURLConnection.HTTP_FORBIDDEN, "Forbidden")

private fun empty(status: Int, reason: String) =
    WebResourceResponse("text/plain", Utf8, status, reason, SecurityHeaders, ByteArrayInputStream(ByteArray(0)))

/** Serves the files of one folder of the app's assets, and nothing above it. */
internal class AssetFolderHandler(
    private val assets: AssetManager,
    private val folder: String,
) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): WebResourceResponse {
        if (!isPlainPath(path)) return notFound()
        val data = try {
            assets.open("$folder/$path")
        } catch (_: IOException) {
            // Not there, or a folder.
            return notFound()
        }
        val mediaType = assetMediaType(path)
        return served(mediaType, Utf8.takeIf { mediaType in TextMediaTypes }, data)
    }
}
