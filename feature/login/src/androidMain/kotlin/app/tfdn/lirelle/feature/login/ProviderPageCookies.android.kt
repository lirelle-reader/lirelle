package app.tfdn.lirelle.feature.login

import android.webkit.CookieManager
import android.webkit.WebStorage

internal actual fun platformWebCookies(): WebCookies = AndroidWebCookies

/**
 * The store every WebView of the app shares, and the pages' storage. Only the provider's pages keep anything
 * there: the reader's WebView answers each of its requests itself, from the app, and keeps no storage.
 */
internal object AndroidWebCookies : WebCookies {
    override fun cookies(url: String): String? = CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }

    override fun clearAll() {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
    }
}
