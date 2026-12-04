package org.thisisthepy.compose.window.apple.webview

import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.cValue
import kotlinx.cinterop.convert
import kotlinx.cinterop.objcPtr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import org.thisisthepy.compose.window.BridgeMessage
import org.thisisthepy.compose.window.NavigationDecision
import org.thisisthepy.compose.window.WebFocusDirection
import org.thisisthepy.compose.window.WebResourceExchange
import org.thisisthepy.compose.window.WebResourceReply
import org.thisisthepy.compose.window.WebResourceRequest
import org.thisisthepy.compose.window.WebView
import org.thisisthepy.compose.window.WebViewAvailability
import org.thisisthepy.compose.window.WebViewBridge
import org.thisisthepy.compose.window.WebViewConfig
import org.thisisthepy.compose.window.WebViewHost
import org.thisisthepy.compose.window.WebViewListener
import org.thisisthepy.compose.window.WebViewOrigins
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSJSONSerialization
import platform.Foundation.NSJSONWritingFragmentsAllowed
import platform.Foundation.NSJSONWritingWithoutEscapingSlashes
import platform.Foundation.NSOperatingSystemVersion
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSString
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorNetworkConnectionLost
import platform.Foundation.NSURLRequest
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.HTTPBody
import platform.Foundation.HTTPMethod
import platform.Foundation.allHTTPHeaderFields
import platform.Foundation.create
import platform.Foundation.dataWithBytes
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationTypeFormSubmitted
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKSecurityOrigin
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKURLSchemeHandlerProtocol
import platform.WebKit.WKURLSchemeTaskProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.WebKit.WKWindowFeatures
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * The [WebViewHost] of macOS and iOS: a `WKWebView` from the system's WebKit, which nothing
 * ships. The view it makes is an `NSView` on macOS and a `UIView` on iOS, placed with
 * `NativeViews.attach` (macOS) or the renderer's native view (iOS). Everything runs on the main
 * thread, which pumps every window on both.
 */
class AppleWebViewHost : WebViewHost {
    override val availability: WebViewAvailability = WebViewAvailability.Available

    override fun create(config: WebViewConfig, listener: WebViewListener): WebView =
        AppleWebView(config, listener).also { it.start() }
}

private fun atLeast(version: Pair<Long, Long>): Boolean = atLeast(version.first, version.second)

private fun atLeast(major: Long, minor: Long): Boolean =
    NSProcessInfo.processInfo.isOperatingSystemAtLeastVersion(
        cValue<NSOperatingSystemVersion> {
            majorVersion = major
            minorVersion = minor
            patchVersion = 0
        },
    )

/** Runs [block] on the main thread: now when already there, else next on the main queue. */
private fun onMain(block: () -> Unit) {
    if (NSThread.isMainThread) block() else dispatch_async(dispatch_get_main_queue(), block)
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.convert()) }

private fun NSData.toByteArray(): ByteArray =
    if (length.toInt() == 0) ByteArray(0) else bytes!!.reinterpret<kotlinx.cinterop.ByteVar>().readBytes(length.toInt())

/** `protocol://host[:port]` of [origin], the form [WebViewOrigins] reads. */
private fun WKSecurityOrigin.asUrl(): String =
    "$protocol://$host" + if (port != 0L) ":$port" else ""

/**
 * The website data store of [directory]: a store of its own per directory where the system has
 * them (macOS 14, iOS 17), named by a UUID made from the directory, so the same directory finds
 * the same cookies next run. Before those every named profile shares the application's default
 * store.
 */
private fun dataStoreFor(directory: String?): WKWebsiteDataStore = when {
    directory == null -> WKWebsiteDataStore.nonPersistentDataStore()
    atLeast(SYSTEM_WITH_DATA_STORES) -> WKWebsiteDataStore.dataStoreForIdentifier(uuidOf(directory))
    else -> WKWebsiteDataStore.defaultDataStore()
}

/** A name-based UUID (version 8, RFC 9562) from the SHA-256 of [name]. */
@OptIn(ExperimentalUnsignedTypes::class)
private fun uuidOf(name: String): NSUUID {
    val bytes = name.encodeToByteArray()
    val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
    digest.usePinned { out ->
        bytes.usePinned { CC_SHA256(if (bytes.isEmpty()) null else it.addressOf(0), bytes.size.convert(), out.addressOf(0)) }
    }
    digest[6] = ((digest[6].toInt() and 0x0f) or 0x80).toUByte()
    digest[8] = ((digest[8].toInt() and 0x3f) or 0x80).toUByte()
    return digest.usePinned { NSUUID(uUIDBytes = it.addressOf(0)) }
}

internal class AppleWebView(
    private val config: WebViewConfig,
    private val listener: WebViewListener,
) : WebView {
    private val origins = WebViewOrigins(config.schemes.keys)
    private var view: WKWebView? = null
    private var ready = false
    private var destroyed = false

    /** The requests of every custom scheme still waiting for an answer, by task. */
    private val pending = mutableMapOf<WKURLSchemeTaskProtocol, WebResourceExchange>()

    // The delegates WebKit holds weakly (navigation, UI) or strongly (messages, schemes); kept
    // here, and let go of on destroy.
    private val navigation = Navigation()
    private val ui = Ui()
    private val messages = Messages()
    private val schemes = Schemes()

    override val handle: Long
        get() = if (ready) view?.objcPtr()?.toLong() ?: 0L else 0L

    fun start() {
        val configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = dataStoreFor(config.profileDirectory)
        config.userAgentSuffix?.let { configuration.applicationNameForUserAgent = it }
        for (scheme in config.schemes.keys) configuration.setURLSchemeHandler(schemes, forURLScheme = scheme)
        val content: WKUserContentController = configuration.userContentController
        content.addScriptMessageHandler(messages, name = WebViewBridge.HANDLER_NAME)
        val post = "s => window.webkit.messageHandlers.${WebViewBridge.HANDLER_NAME}.postMessage(s)"
        // WKWebView's title is reached by key-value observing, which Kotlin/Native cannot
        // override, so the bridge script reports the title.
        for (source in listOf(WebViewBridge.documentStartScript(post, reportTitle = true)) + config.documentStartScripts) {
            content.addUserScript(
                WKUserScript(
                    source = source,
                    injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart,
                    forMainFrameOnly = true,
                ),
            )
        }

        val webView = WKWebView(frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = configuration)
        webView.navigationDelegate = navigation
        webView.UIDelegate = ui
        // isInspectable came in macOS 13.3 and iOS 16.4; before it, the inspector is off.
        if (atLeast(SYSTEM_WITH_INSPECTABLE)) webView.inspectable = config.devTools
        view = webView

        // onReady always comes after create returns, as on Windows, where creation is
        // asynchronous; the first page loads after it.
        dispatch_async(dispatch_get_main_queue()) {
            if (destroyed) return@dispatch_async
            ready = true
            listener.onReady(this)
            when {
                config.url != null -> loadUrl(config.url!!)
                config.html != null -> loadHtml(config.html!!, config.baseUrl)
            }
        }
    }

    override fun loadUrl(url: String) {
        val webView = view ?: return
        val nsUrl = NSURL.URLWithString(url)
        if (nsUrl == null) {
            listener.onLoadFinished(url, success = false)
            return
        }
        origins.loadedByApplication(url)
        webView.loadRequest(NSURLRequest.requestWithURL(nsUrl))
    }

    override fun loadHtml(html: String, baseUrl: String?) {
        val webView = view ?: return
        origins.loadedByApplication(baseUrl)
        webView.loadHTMLString(html, baseURL = baseUrl?.let { NSURL.URLWithString(it) })
    }

    override fun reload() {
        view?.reload()
    }

    override fun stop() {
        view?.stopLoading()
    }

    override fun goBack() {
        view?.goBack()
    }

    override fun goForward() {
        view?.goForward()
    }

    override fun evaluateJavaScript(script: String, onResult: (Result<String>) -> Unit) {
        val webView = view ?: return
        webView.evaluateJavaScript(script) { value, error ->
            onResult(if (error != null) Result.failure(IllegalStateException(error.localizedDescription)) else toJson(value))
        }
    }

    private fun toJson(value: Any?): Result<String> {
        if (value == null) return Result.success("null")
        val data = NSJSONSerialization.dataWithJSONObject(value, options = NSJSONWritingFragmentsAllowed or NSJSONWritingWithoutEscapingSlashes, error = null)
            ?: return Result.failure(IllegalStateException("the script's value has no JSON form"))
        return Result.success(NSString.create(data = data, encoding = NSUTF8StringEncoding).toString())
    }

    override fun postMessage(json: String) {
        val webView = view ?: return
        if (!origins.isOwn(webView.URL?.absoluteString)) return
        webView.evaluateJavaScript(WebViewBridge.deliverScript(json), completionHandler = null)
    }

    override fun setZoom(factor: Double) {
        view?.pageZoom = factor
    }

    override fun focus(direction: WebFocusDirection) {
        val webView = view ?: return
        takeKeyboard(webView)
        WebViewBridge.focusScript(direction)?.let { webView.evaluateJavaScript(it, completionHandler = null) }
    }

    override fun destroy() {
        val webView = view ?: return
        destroyed = true
        ready = false
        view = null
        webView.stopLoading()
        val waiting = pending.values.toList()
        pending.clear()
        for (exchange in waiting) exchange.cancel()
        webView.configuration.userContentController.removeScriptMessageHandlerForName(WebViewBridge.HANDLER_NAME)
        webView.navigationDelegate = null
        webView.UIDelegate = null
    }

    private inner class Navigation : NSObject(), WKNavigationDelegateProtocol {
        @ObjCSignatureOverride
        override fun webView(
            webView: WKWebView,
            decidePolicyForNavigationAction: WKNavigationAction,
            decisionHandler: (WKNavigationActionPolicy) -> Unit,
        ) {
            val action = decidePolicyForNavigationAction
            val target: WKFrameInfo? = action.targetFrame
            // No target frame: a new window (target=_blank). WebKit goes on to the UI delegate,
            // which reports it and opens nothing.
            if (target == null) {
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
                return
            }
            val userInitiated = action.navigationType == WKNavigationTypeLinkActivated ||
                action.navigationType == WKNavigationTypeFormSubmitted
            val url = action.request.URL?.absoluteString ?: ""
            val decision = listener.onNavigationStarting(url, target.mainFrame, userInitiated)
            decisionHandler(
                if (decision == NavigationDecision.Allow) WKNavigationActionPolicy.WKNavigationActionPolicyAllow
                else WKNavigationActionPolicy.WKNavigationActionPolicyCancel,
            )
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
            listener.onLoadFinished(webView.URL?.absoluteString ?: "", success = true)
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) {
            failed(webView, withError)
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) {
            failed(webView, withError)
        }

        private fun failed(webView: WKWebView, error: NSError) {
            // A navigation replaced by another one is not a failed load.
            if (error.domain == NSURLErrorDomain && error.code == NSURLErrorCancelled) return
            val url = (error.userInfo["NSErrorFailingURLStringKey"] as? String) ?: webView.URL?.absoluteString ?: ""
            listener.onLoadFinished(url, success = false)
        }

        override fun webViewWebContentProcessDidTerminate(webView: WKWebView) {
            listener.onProcessGone("the web content process ended")
        }
    }

    private inner class Ui : NSObject(), WKUIDelegateProtocol {
        @ObjCSignatureOverride
        override fun webView(
            webView: WKWebView,
            createWebViewWithConfiguration: WKWebViewConfiguration,
            forNavigationAction: WKNavigationAction,
            windowFeatures: WKWindowFeatures,
        ): WKWebView? {
            listener.onNewWindowRequested(forNavigationAction.request.URL?.absoluteString ?: "")
            return null
        }
    }

    private inner class Messages : NSObject(), WKScriptMessageHandlerProtocol {
        override fun userContentController(
            userContentController: WKUserContentController,
            didReceiveScriptMessage: WKScriptMessage,
        ) {
            val message = didReceiveScriptMessage
            val frame = message.frameInfo
            if (!frame.mainFrame) return
            // Title and focus are any page's, so Tab leaves a foreign page too; a message is
            // taken only from a page that is the application's own.
            when (val parsed = BridgeMessage.parse(message.body as? String ?: return)) {
                is BridgeMessage.Title -> listener.onTitleChanged(parsed.title)
                is BridgeMessage.FocusLeaving -> listener.onFocusLeaving(parsed.direction)
                is BridgeMessage.Message -> if (origins.isOwn(frame.securityOrigin.asUrl())) listener.onMessage(parsed.json)
                null -> Unit
            }
        }
    }

    private inner class Schemes : NSObject(), WKURLSchemeHandlerProtocol {
        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, startURLSchemeTask: WKURLSchemeTaskProtocol) {
            val task = startURLSchemeTask
            val nsRequest = task.request
            val url = nsRequest.URL
            val handler = url?.scheme?.lowercase()?.let { config.schemes[it] }
            if (url == null || handler == null) {
                task.didFailWithError(NSError.errorWithDomain(NSURLErrorDomain, NSURLErrorNetworkConnectionLost, null))
                return
            }
            @Suppress("UNCHECKED_CAST")
            val headers = (nsRequest.allHTTPHeaderFields as Map<Any?, Any?>?)
                ?.entries?.associate { (k, v) -> k.toString() to v.toString() } ?: emptyMap()
            val request = WebResourceRequest(
                url = url.absoluteString ?: "",
                method = nsRequest.HTTPMethod ?: "GET",
                headers = headers,
                body = nsRequest.HTTPBody?.toByteArray(),
            )
            val exchange = WebResourceExchange(
                request,
                respond = { status, responseHeaders, body ->
                    pending.remove(task)
                    val response = NSHTTPURLResponse(
                        uRL = url,
                        statusCode = status.convert(),
                        HTTPVersion = "HTTP/1.1",
                        headerFields = responseHeaders as Map<Any?, *>,
                    )
                    task.didReceiveResponse(response)
                    task.didReceiveData(body.toNSData())
                    task.didFinish()
                },
                fail = {
                    pending.remove(task)
                    task.didFailWithError(NSError.errorWithDomain(NSURLErrorDomain, NSURLErrorNetworkConnectionLost, null))
                },
            )
            pending[task] = exchange
            handler.handle(
                request,
                object : WebResourceReply {
                    override fun respond(status: Int, headers: Map<String, String>, body: ByteArray) =
                        onMain { exchange.respond(status, headers, body) }

                    override fun fail() = onMain { exchange.fail() }
                },
            )
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, stopURLSchemeTask: WKURLSchemeTaskProtocol) {
            pending.remove(stopURLSchemeTask)?.cancel()
        }
    }
}
