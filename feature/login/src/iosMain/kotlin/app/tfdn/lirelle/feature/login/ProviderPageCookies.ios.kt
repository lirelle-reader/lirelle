@file:OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)

package app.tfdn.lirelle.feature.login

import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import platform.Foundation.NSDate
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieStorage
import platform.Foundation.NSURL
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.WebKit.WKHTTPCookieStore
import platform.WebKit.WKHTTPCookieStoreObserverProtocol
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

internal actual fun platformWebCookies(): WebCookies = IosWebCookies

/**
 * The iOS `WKWebView` cookie and website-data store (`WKWebsiteDataStore.defaultDataStore()`).
 *
 * `WKHTTPCookieStore` is asynchronous, while [WebCookies.cookies] is synchronous, so [IosWebCookies]
 * keeps an in-memory snapshot updated via `WKHTTPCookieStoreObserverProtocol` and explicit
 * [refreshSnapshot] calls from [ProviderWebView] on navigation and URL changes.
 */
internal object IosWebCookies : WebCookies {
    private val snapshot = AtomicReference<List<NSHTTPCookie>>(emptyList())

    private val observer = object : NSObject(), WKHTTPCookieStoreObserverProtocol {
        override fun cookiesDidChangeInCookieStore(cookieStore: WKHTTPCookieStore) {
            refreshFrom(cookieStore)
        }
    }

    init {
        val cookieStore = WKWebsiteDataStore.defaultDataStore().httpCookieStore
        cookieStore.addObserver(observer)
        refreshFrom(cookieStore)
    }

    /** Refreshes the in-memory cookie snapshot from `WKHTTPCookieStore` and invokes [onUpdated]. */
    fun refreshSnapshot(onUpdated: () -> Unit = {}) {
        refreshFrom(WKWebsiteDataStore.defaultDataStore().httpCookieStore, onUpdated)
    }

    override fun cookies(url: String): String? =
        formatMatchingCookies(snapshot.load(), url)

    override fun clearAll() {
        snapshot.store(emptyList())
        val dataStore = WKWebsiteDataStore.defaultDataStore()
        val cookieStore = dataStore.httpCookieStore
        cookieStore.getAllCookies { existing ->
            existing.orEmpty().filterIsInstance<NSHTTPCookie>().forEach { cookie ->
                cookieStore.deleteCookie(cookie, completionHandler = null)
            }
        }
        dataStore.removeDataOfTypes(
            dataTypes = WKWebsiteDataStore.allWebsiteDataTypes(),
            modifiedSince = NSDate.dateWithTimeIntervalSince1970(0.0),
        ) {}
        val shared = NSHTTPCookieStorage.sharedHTTPCookieStorage
        shared.cookies.orEmpty().filterIsInstance<NSHTTPCookie>().forEach { shared.deleteCookie(it) }
    }

    private fun refreshFrom(cookieStore: WKHTTPCookieStore, onUpdated: () -> Unit = {}) {
        cookieStore.getAllCookies { existing ->
            val list = existing.orEmpty().filterIsInstance<NSHTTPCookie>()
            snapshot.store(list)
            onUpdated()
        }
    }
}

/**
 * Formats the [cookies] that a browser sends to [url] as a `Cookie` header (`a=1; b=2`), longest paths first.
 * Returns null when [url] is invalid or no cookies match.
 */
internal fun formatMatchingCookies(
    cookies: List<NSHTTPCookie>,
    url: String,
    nowEpochSeconds: Double = NSDate().timeIntervalSince1970,
): String? {
    val nsUrl = NSURL.URLWithString(url) ?: return null
    val host = nsUrl.host?.lowercase() ?: return null
    val isHttps = nsUrl.scheme?.equals("https", ignoreCase = true) == true
    val path = nsUrl.path?.ifEmpty { "/" } ?: "/"

    val matched = cookies
        .filter { cookie ->
            cookieMatchesUrl(
                cookie = cookie,
                host = host,
                path = path,
                isHttps = isHttps,
                nowEpochSeconds = nowEpochSeconds,
            )
        }
        .sortedByDescending { it.path.length }
    if (matched.isEmpty()) return null
    return matched.joinToString("; ") { "${it.name}=${it.value}" }.takeIf { it.isNotBlank() }
}

private fun cookieMatchesUrl(
    cookie: NSHTTPCookie,
    host: String,
    path: String,
    isHttps: Boolean,
    nowEpochSeconds: Double,
): Boolean {
    if (cookie.isSecure() && !isHttps) return false
    val expires = cookie.expiresDate
    if (expires != null && expires.timeIntervalSince1970 <= nowEpochSeconds) return false
    if (!domainMatches(cookie.domain.lowercase(), host)) return false
    return pathMatches(cookie.path, path)
}

private fun domainMatches(cookieDomain: String, requestHost: String): Boolean {
    val normalized = cookieDomain.removePrefix(".")
    if (normalized.isEmpty()) return false
    if (requestHost == normalized) return true
    return cookieDomain.startsWith(".") && requestHost.endsWith(".$normalized")
}

private fun pathMatches(cookiePath: String, requestPath: String): Boolean {
    if (cookiePath.isEmpty() || cookiePath == "/") return true
    if (requestPath == cookiePath) return true
    val prefix = if (cookiePath.endsWith("/")) cookiePath else "$cookiePath/"
    return requestPath.startsWith(prefix)
}
