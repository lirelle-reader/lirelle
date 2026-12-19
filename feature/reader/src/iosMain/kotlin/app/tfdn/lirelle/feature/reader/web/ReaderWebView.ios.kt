package app.tfdn.lirelle.feature.reader.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitView
import app.tfdn.lirelle.core.reader.archive.EpubArchive
import app.tfdn.lirelle.feature.reader.BookContent
import app.tfdn.lirelle.feature.reader.bridge.BridgeCodec
import app.tfdn.lirelle.feature.reader.bridge.HostMessage
import app.tfdn.lirelle.feature.reader.bridge.PageMessage
import app.tfdn.lirelle.feature.reader.bridge.ReaderEngine
import app.tfdn.lirelle.feature.reader.resources.Res
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.IOException
import okio.Path
import platform.Foundation.HTTPMethod
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.create
import platform.UIKit.UIColor
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKURLSchemeHandlerProtocol
import platform.WebKit.WKURLSchemeTaskProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior

private const val ReaderScheme = "lirelle-reader"
private const val ReaderHost = "app"
private const val ReaderPageUrl = "$ReaderScheme://$ReaderHost/reader/index.html"
private const val BridgeName = "lirelleHost"
private const val PendingMessages = 256
private const val HttpOk = 200
private const val HttpForbidden = 403
private const val HttpNotFound = 404

private val BridgeBootstrapScript = """
    window.$BridgeName = {
        postMessage: function(message) {
            window.webkit.messageHandlers.$BridgeName.postMessage(String(message));
        }
    };
""".trimIndent()

@Composable
actual fun ReaderWebView(
    book: BookContent?,
    onEngine: (ReaderEngine) -> Unit,
    modifier: Modifier,
    background: Color,
) {
    val currentOnEngine by rememberUpdatedState(onEngine)
    val host = remember { IosReaderWebViewHost() }
    DisposableEffect(host) {
        currentOnEngine(host.engine)
        onDispose { host.destroy() }
    }
    DisposableEffect(host, book) {
        host.serve(book)
        onDispose { }
    }
    UIKitView(
        factory = { host.webView },
        modifier = modifier,
        update = { view ->
            val uiColor = background.toUIColor()
            view.backgroundColor = uiColor
            view.scrollView.backgroundColor = uiColor
        },
    )
}

@OptIn(ExperimentalForeignApi::class)
private class IosReaderWebViewHost {
    private val books = BookServer()
    private val incoming = Channel<PageMessage>(PendingMessages, BufferOverflow.DROP_OLDEST)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var destroyed = false

    private val schemeHandler = ReaderSchemeHandler(books, scope)
    private val messageHandler = ReaderMessageHandler { data ->
        val message = BridgeCodec.decode(data)
        if (message != null) incoming.trySend(message)
    }

    val webView: WKWebView

    val engine: ReaderEngine = object : ReaderEngine {
        override val messages: Flow<PageMessage> = incoming.receiveAsFlow()
        override val bookBase: StateFlow<String?> = books.base

        override fun send(message: HostMessage) {
            if (!destroyed) {
                webView.evaluateJavaScript(BridgeCodec.receiveCall(message), completionHandler = null)
            }
        }
    }

    init {
        val controller = WKUserContentController()
        controller.addUserScript(
            WKUserScript(
                source = BridgeBootstrapScript,
                injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                forMainFrameOnly = true,
            ),
        )
        controller.addScriptMessageHandler(messageHandler, name = BridgeName)

        val config = WKWebViewConfiguration().apply {
            userContentController = controller
            allowsInlineMediaPlayback = true
            preferences.javaScriptCanOpenWindowsAutomatically = false
            setURLSchemeHandler(schemeHandler, forURLScheme = ReaderScheme)
        }

        webView = LirelleWKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = config).apply {
            opaque = false
            scrollView.bounces = false
            scrollView.contentInsetAdjustmentBehavior =
                UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        }

        NSURL.URLWithString(ReaderPageUrl)?.let { url ->
            webView.loadRequest(NSURLRequest.requestWithURL(url))
        }
    }

    fun serve(content: BookContent?) = books.serve(content)

    fun destroy() {
        if (destroyed) return
        destroyed = true
        books.serve(null)
        webView.stopLoading()
        webView.configuration.userContentController.removeScriptMessageHandlerForName(BridgeName)
        scope.cancel()
        incoming.close()
    }
}

private class ReaderMessageHandler(
    private val onMessage: (String) -> Unit,
) : NSObject(), WKScriptMessageHandlerProtocol {
    override fun userContentController(
        userContentController: WKUserContentController,
        didReceiveScriptMessage: WKScriptMessage,
    ) {
        val frame = didReceiveScriptMessage.frameInfo
        if (!frame.isMainFrame()) return
        val origin = frame.securityOrigin
        if (origin.protocol != ReaderScheme || origin.host != ReaderHost) return
        val body = didReceiveScriptMessage.body as? String ?: return
        onMessage(body)
    }
}

private class ReaderSchemeHandler(
    private val books: BookServer,
    private val scope: CoroutineScope,
) : NSObject(), WKURLSchemeHandlerProtocol {
    private val activeTasks = mutableSetOf<WKURLSchemeTaskProtocol>()

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, startURLSchemeTask: WKURLSchemeTaskProtocol) {
        activeTasks.add(startURLSchemeTask)
        val request = startURLSchemeTask.request
        val url = request.URL
        val method = request.HTTPMethod ?: "GET"
        if (!isAllowedRequest(url, method)) {
            finish(startURLSchemeTask, HttpForbidden, "text/plain; charset=utf-8", ByteArray(0))
            return
        }
        val path = url?.path ?: ""
        when {
            path.startsWith("/reader/") || path.startsWith("/fonts/") ->
                serveAsset(startURLSchemeTask, url!!, path.removePrefix("/"))
            path.startsWith(BookPrefix) -> serveBook(startURLSchemeTask, url!!, path.removePrefix(BookPrefix))
            else -> finish(startURLSchemeTask, HttpNotFound, "text/plain; charset=utf-8", ByteArray(0), url)
        }
    }

    private fun isAllowedRequest(url: NSURL?, method: String): Boolean =
        url != null && method == "GET" && url.scheme == ReaderScheme && url.host == ReaderHost

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, stopURLSchemeTask: WKURLSchemeTaskProtocol) {
        activeTasks.remove(stopURLSchemeTask)
    }

    private fun serveAsset(task: WKURLSchemeTaskProtocol, url: NSURL, relativePath: String) {
        if (!isPlainPath(relativePath)) {
            finish(task, HttpNotFound, "text/plain; charset=utf-8", ByteArray(0), url)
            return
        }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { Res.readBytes("files/$relativePath") }.getOrNull()
            }
            if (task !in activeTasks) return@launch
            if (bytes == null) {
                finish(task, HttpNotFound, "text/plain; charset=utf-8", ByteArray(0), url)
            } else {
                val mediaType = assetMediaType(relativePath)
                val contentType = if (mediaType in TextMediaTypes) "$mediaType; charset=$Utf8" else mediaType
                finish(task, HttpOk, contentType, bytes, url)
            }
        }
    }

    private fun serveBook(task: WKURLSchemeTaskProtocol, url: NSURL, subPath: String) {
        val book = books.current()
        val token = subPath.substringBefore('/')
        val entry = subPath.substringAfter('/', missingDelimiterValue = "")
        if (book == null || !books.matches(token, book)) {
            finish(task, HttpNotFound, "text/plain; charset=utf-8", ByteArray(0), url)
            return
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                readBookEntry(book, entry)
            }
            if (task !in activeTasks) return@launch
            if (result == null) {
                finish(task, HttpNotFound, "text/plain; charset=utf-8", ByteArray(0), url)
            } else {
                finish(task, HttpOk, result.first, result.second, url)
            }
        }
    }

    private fun readBookEntry(book: ServedBook, entry: String): Pair<String, ByteArray>? =
        when (val content = book.content) {
            is BookContent.Epub -> readEpubEntry(content.archive, book.index, entry)
            is BookContent.Whole -> if (entry == BookWholeName) readWholeFile(content.file) else null
        }

    private fun readEpubEntry(archive: EpubArchive, index: ByteArray?, entry: String): Pair<String, ByteArray>? {
        if (entry == BookIndexName && index != null) {
            return "$JsonMediaType; charset=$Utf8" to index
        }
        val bytes = archive.readEntry(entry) ?: return null
        return archive.mediaType(entry) to bytes
    }

    private fun readWholeFile(file: Path): Pair<String, ByteArray>? = try {
        val bytes = FileSystem.SYSTEM.read(file) { readByteArray() }
        BinaryMediaType to bytes
    } catch (_: IOException) {
        null
    }

    private fun finish(
        task: WKURLSchemeTaskProtocol,
        status: Int,
        contentType: String,
        bytes: ByteArray,
        url: NSURL? = task.request.URL,
    ) {
        if (!activeTasks.remove(task)) return
        val targetUrl = url ?: NSURL.URLWithString(ReaderPageUrl)!!
        val headers = SecurityHeaders.toMutableMap().apply {
            put("Content-Type", contentType)
            put("Content-Length", bytes.size.toString())
        }
        val response = NSHTTPURLResponse(
            uRL = targetUrl,
            statusCode = status.toLong(),
            HTTPVersion = "HTTP/1.1",
            headerFields = headers as Map<Any?, *>,
        )
        task.didReceiveResponse(response)
        if (bytes.isNotEmpty()) {
            task.didReceiveData(bytes.toNSData())
        }
        task.didFinish()
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun ByteArray.toNSData(): NSData = usePinned { pinned ->
    NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
}

private fun Color.toUIColor(): UIColor = UIColor(
    red = red.toDouble(),
    green = green.toDouble(),
    blue = blue.toDouble(),
    alpha = alpha.toDouble(),
)

@OptIn(ExperimentalForeignApi::class)
private class LirelleWKWebView(
    frame: CValue<CGRect>,
    configuration: WKWebViewConfiguration,
) : WKWebView(frame = frame, configuration = configuration) {
    override fun canPerformAction(action: COpaquePointer?, withSender: Any?): Boolean = false
}
