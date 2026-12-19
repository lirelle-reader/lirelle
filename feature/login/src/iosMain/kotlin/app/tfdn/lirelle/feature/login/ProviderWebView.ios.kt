@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.feature.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.session.ServerKind
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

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
    // WKWebView holds navigationDelegate weakly; keep a strong reference for the composable's lifetime.
    val delegate = remember(page, cookies) {
        IosProviderNavigationDelegate(
            kind = page.kind,
            serverUrl = page.serverUrl,
            hasSessionCookie = { cookies.hasSessionCookie(page.kind, page.serverUrl) },
            onOutcome = onOutcome,
            onGone = onGone,
            onPage = onPage,
        )
    }
    UIKitView(
        factory = {
            cookies.forgetAll()
            val config = WKWebViewConfiguration().apply {
                applicationNameForUserAgent = userAgent.app
            }
            WKWebView(frame = CGRectZero.readValue(), configuration = config).apply {
                navigationDelegate = delegate
                NSURL.URLWithString(page.address)?.let { url ->
                    loadRequest(NSURLRequest.requestWithURL(url))
                }
            }
        },
        modifier = modifier,
        onRelease = { webView ->
            webView.stopLoading()
            webView.navigationDelegate = null
            cookies.forgetAll()
        },
    )
}

private class IosProviderNavigationDelegate(
    private val kind: ServerKind,
    private val serverUrl: String,
    private val hasSessionCookie: () -> Boolean,
    private val onOutcome: (ProviderPageOutcome) -> Unit,
    private val onGone: () -> Unit,
    private val onPage: (String) -> Unit,
) : NSObject(), WKNavigationDelegateProtocol {
    private var ended = false

    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        val isMainFrame = decidePolicyForNavigationAction.targetFrame?.mainFrame ?: true
        val url = decidePolicyForNavigationAction.request.URL?.absoluteString
        if (isMainFrame && url != null && arrived(url)) {
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
        } else {
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
        }
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didStartProvisionalNavigation: WKNavigation?) {
        val url = webView.URL?.absoluteString ?: return
        onPage(url)
        if (arrived(url)) webView.stopLoading()
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
        val url = webView.URL?.absoluteString ?: return
        onPage(url)
        if (arrived(url)) webView.stopLoading()
    }

    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
        if (!ended) {
            ended = true
            onGone()
        }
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
