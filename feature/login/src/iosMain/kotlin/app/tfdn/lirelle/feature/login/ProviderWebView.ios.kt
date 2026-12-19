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
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

private const val UrlChangeHandlerName = "lirelleUrlChange"

private val SpaUrlObserverScript = """
    (function() {
        var notify = function() {
            try {
                window.webkit.messageHandlers.$UrlChangeHandlerName.postMessage(window.location.href);
            } catch (e) {}
        };
        var wrap = function(name) {
            var orig = history[name];
            if (!orig) return;
            history[name] = function() {
                var res = orig.apply(this, arguments);
                notify();
                return res;
            };
        };
        wrap('pushState');
        wrap('replaceState');
        window.addEventListener('popstate', notify);
        window.addEventListener('hashchange', notify);
    })();
""".trimIndent()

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
            val contentController = WKUserContentController().apply {
                addUserScript(
                    WKUserScript(
                        source = SpaUrlObserverScript,
                        injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                        forMainFrameOnly = true,
                    ),
                )
                addScriptMessageHandler(delegate, name = UrlChangeHandlerName)
            }
            val config = WKWebViewConfiguration().apply {
                applicationNameForUserAgent = userAgent.app
                userContentController = contentController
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
            webView.configuration.userContentController.removeScriptMessageHandlerForName(UrlChangeHandlerName)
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
) : NSObject(), WKNavigationDelegateProtocol, WKScriptMessageHandlerProtocol {
    private var ended = false

    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
        val url = didReceiveScriptMessage.body as? String ?: return
        val webView = didReceiveScriptMessage.webView ?: return
        onPage(url)
        checkWithFreshCookies(webView, url)
    }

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
        checkWithFreshCookies(webView, url)
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
        val url = webView.URL?.absoluteString ?: return
        onPage(url)
        checkWithFreshCookies(webView, url)
    }

    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
        if (!ended) {
            ended = true
            onGone()
        }
    }

    private fun checkWithFreshCookies(webView: WKWebView, url: String) {
        if (ended) return
        if (arrived(url)) {
            webView.stopLoading()
            return
        }
        IosWebCookies.refreshSnapshot {
            if (arrived(url)) webView.stopLoading()
        }
    }

    private fun arrived(url: String): Boolean {
        if (ended) return true
        val outcome = providerPageOutcome(kind, serverUrl, url, hasSessionCookie) ?: return false
        ended = true
        onOutcome(outcome)
        return true
    }
}
