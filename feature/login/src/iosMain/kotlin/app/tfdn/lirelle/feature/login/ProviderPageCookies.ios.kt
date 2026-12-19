package app.tfdn.lirelle.feature.login

import platform.Foundation.NSDate
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieStorage
import platform.Foundation.NSURL
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.WebKit.WKWebsiteDataStore

internal actual fun platformWebCookies(): WebCookies = IosWebCookies

/**
 * The iOS WebKit and shared HTTP cookie stores. Clears all website data in `WKWebsiteDataStore`
 * and all cookies in `NSHTTPCookieStorage`.
 */
internal object IosWebCookies : WebCookies {
    override fun cookies(url: String): String? {
        val nsUrl = NSURL.URLWithString(url) ?: return null
        val stored = NSHTTPCookieStorage.sharedHTTPCookieStorage
            .cookiesForURL(nsUrl)
            .orEmpty()
            .filterIsInstance<NSHTTPCookie>()
            .sortedByDescending { it.path.length }
        if (stored.isEmpty()) return null
        return stored.joinToString("; ") { "${it.name}=${it.value}" }.takeIf { it.isNotBlank() }
    }

    override fun clearAll() {
        val storage = NSHTTPCookieStorage.sharedHTTPCookieStorage
        storage.cookies.orEmpty().filterIsInstance<NSHTTPCookie>().forEach { storage.deleteCookie(it) }
        val dataStore = WKWebsiteDataStore.defaultDataStore()
        dataStore.removeDataOfTypes(
            dataTypes = WKWebsiteDataStore.allWebsiteDataTypes(),
            modifiedSince = NSDate.dateWithTimeIntervalSince1970(0.0),
        ) {}
    }
}
