package app.tfdn.lirelle.feature.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.session.ServerKind

@Composable
internal actual fun ProviderWebView(
    page: ProviderPage,
    cookies: ProviderPageCookies,
    userAgent: UserAgent,
    onOutcome: (ProviderPageOutcome) -> Unit,
    onGone: () -> Unit,
    onPage: (String) -> Unit,
    modifier: Modifier,
) {
    AndroidView(
        factory = { context ->
            cookies.forgetAll()
            WebView(context).apply {
                configureProviderWebView(this, userAgent)
                webViewClient = ProviderPageClient(
                    kind = page.kind,
                    serverUrl = page.serverUrl,
                    hasSessionCookie = { cookies.hasSessionCookie(page.kind, page.serverUrl) },
                    onOutcome = onOutcome,
                    onGone = onGone,
                    onPage = onPage,
                )
                loadUrl(page.address)
            }
        },
        modifier = modifier,
        onRelease = { webView -> releaseProviderWebView(webView, cookies) },
    )
}

/**
 * The settings of a WebView that shows a provider's sign-in pages: scripts, which those pages need (Authentik's
 * are an application), and nothing more — no file, no content of the device, no bridge to the app, no window of
 * its own, no cleartext part in a secure page. It says what it is: the WebView's own user agent, followed by
 * Lirelle's name and version ([providerUserAgent]).
 */
// Scripts run only in the provider's and the server's pages; no bridge to the app is added to them.
@SuppressLint("SetJavaScriptEnabled")
internal fun configureProviderWebView(webView: WebView, userAgent: UserAgent) {
    webView.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    webView.settings.apply {
        javaScriptEnabled = true
        // The provider's pages keep their state in the page's storage, as in a browser.
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        setGeolocationEnabled(false)
        userAgentString = providerUserAgent(userAgentString, userAgent)
    }
}

/**
 * Lets go of the WebView of a provider's page, then removes every cookie and the pages' storage once more
 * ([cookies]). The page may have ended while the server's application ran in it, and the WebView outlives that end
 * until here: a response still on its way, or the page's script, may have written again after everything was
 * removed. Destroyed first: nothing of it can write after that, and what it wrote last goes too.
 */
internal fun releaseProviderWebView(webView: WebView, cookies: ProviderPageCookies) {
    webView.stopLoading()
    webView.destroy()
    cookies.forgetAll()
}

/**
 * Watches where the provider's flow leads: the page that ends it for a server of [kind] ([hasSessionCookie] tells
 * whether the WebView holds its session, for a kind that needs it) — or a page in cleartext outside the
 * server, which ends it as unencrypted ([providerPageOutcome]) — is not loaded: the WebView stops there, and
 * [onOutcome] is told what it says, once — whether the WebView asks about going there, starts the page, or comes to
 * show it without either. Each page of the main frame that starts is told to [onPage], for the bar. A renderer that
 * dies ends the page as closed ([onGone]): the app would otherwise be killed with it.
 */
internal class ProviderPageClient(
    private val kind: ServerKind,
    private val serverUrl: String,
    private val hasSessionCookie: () -> Boolean,
    private val onOutcome: (ProviderPageOutcome) -> Unit,
    private val onGone: () -> Unit,
    private val onPage: (String) -> Unit,
) : WebViewClient() {
    private var ended = false

    /** Also asked for the redirects of the main frame: the server ends the flow with one. */
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        request.isForMainFrame && arrived(request.url.toString())

    /** Asked for the main frame only, also when no navigation was asked about first: a first load, some redirects. */
    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        onPage(url)
        if (arrived(url)) view.stopLoading()
    }

    /**
     * Asked for every address the WebView comes to show, a move within the page's own document included, which
     * neither asks about a navigation nor starts a page: an application that moves by itself once the server sent
     * the WebView to it — Kavita's — ends the flow here when the session was not yet held as its page started.
     */
    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
        if (arrived(url)) view.stopLoading()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail?): Boolean {
        if (!ended) {
            ended = true
            onGone()
        }
        return true
    }

    private fun arrived(url: String): Boolean {
        val outcome = providerPageOutcome(kind, serverUrl, url, hasSessionCookie) ?: return false
        if (!ended) {
            ended = true
            onOutcome(outcome)
        }
        return true
    }
}
