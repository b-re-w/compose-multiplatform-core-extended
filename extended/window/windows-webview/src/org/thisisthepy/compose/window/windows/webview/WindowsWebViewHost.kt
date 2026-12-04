package org.thisisthepy.compose.window.windows.webview

import org.thisisthepy.compose.window.BridgeMessage
import org.thisisthepy.compose.window.NavigationDecision
import org.thisisthepy.compose.window.WebFocusDirection
import org.thisisthepy.compose.window.WebResourceReply
import org.thisisthepy.compose.window.WebResourceRequest
import org.thisisthepy.compose.window.WebView
import org.thisisthepy.compose.window.WebViewAvailability
import org.thisisthepy.compose.window.WebViewBridge
import org.thisisthepy.compose.window.WebViewConfig
import org.thisisthepy.compose.window.WebViewHost
import org.thisisthepy.compose.window.WebViewListener
import org.thisisthepy.compose.window.WebViewOrigins

/** What one view says, as the C reports it (`dxc_webview_event`). */
data class Win32WebViewEvent(
    val kind: Int,
    val success: Boolean = false,
    val id: Long = 0,
    val handle: Long = 0,
    val url: String? = null,
    val text: String? = null,
    val method: String? = null,
    val headers: String? = null,
    val body: ByteArray? = null,
) {
    companion object {
        const val READY = 1
        const val FAILED = 2
        const val NEW_WINDOW = 3
        const val LOAD_FINISHED = 4
        const val TITLE_CHANGED = 5
        const val BRIDGE = 6
        const val FOCUS_LEAVING = 7
        const val PROCESS_GONE = 8
        const val RESOURCE = 9
        const val RESOURCE_CANCELLED = 10
        const val SCRIPT_RESULT = 11
        const val RESOURCE_DONE = 12
    }
}

/** Where a view's events go: every call on the window's thread. */
interface Win32WebViewSink {
    fun event(event: Win32WebViewEvent)

    /** True lets the navigation go on. */
    fun navigationStarting(url: String, mainFrame: Boolean, userInitiated: Boolean): Boolean
}

/** What a view is made with, as `dxc_webview_config` takes it. */
data class Win32WebViewSettings(
    val profileDirectory: String?,
    val schemes: List<String>,
    val scripts: List<String>,
    val devTools: Boolean,
    val userAgentSuffix: String?,
    /** A Fixed Version runtime's folder, or null for the installed one. */
    val runtimeDirectory: String? = null,
)

/** One WebView2 view of the C (`dxc_webview_*`), or a test's own. */
interface Win32WebViewNative {
    fun navigate(url: String)
    fun loadHtml(html: String, baseUrl: String?)
    fun reload()
    fun stop()
    fun goBack()
    fun goForward()
    fun source(): String?
    fun evaluate(script: String, id: Long)
    fun setZoom(factor: Double)

    /** 0 programmatic, 1 the first element, 2 the last. */
    fun focus(direction: Int)

    /** From any thread. */
    fun respond(id: Long, status: Int, headers: String, body: ByteArray)

    /** From any thread. */
    fun fail(id: Long)
    fun destroy()
}

/** What [WindowsWebViewHost] asks of WebView2: the C ([Win32CWebViewBackend]), or a test's own. */
interface Win32WebViewBackend {
    /** True with the runtime's version, or false with why there is none. */
    fun available(): Pair<Boolean, String>

    /** Null where [parent] is not a window. */
    fun create(parent: Long, settings: Win32WebViewSettings, sink: Win32WebViewSink): Win32WebViewNative?
}

/**
 * The [WebViewHost] of a Win32 window: WebView2, each view in a child window of its own made
 * against [parentHandle] (the window's HWND, `NativeViews.parentHandle`), which is the handle
 * `NativeViews.attach` takes.
 */
class WindowsWebViewHost internal constructor(
    private val parentHandle: Long,
    private val backend: Win32WebViewBackend,
) : WebViewHost {
    constructor(parentHandle: Long) : this(parentHandle, Win32CWebViewBackend)

    override val availability: WebViewAvailability
        get() {
            val (ok, text) = backend.available()
            return if (ok) WebViewAvailability.Available else WebViewAvailability.Unavailable(text)
        }

    override fun create(config: WebViewConfig, listener: WebViewListener): WebView {
        val view = WindowsWebView(config, listener)
        val settings = Win32WebViewSettings(
            profileDirectory = config.profileDirectory,
            schemes = config.schemes.keys.toList(),
            scripts = listOf(WebViewBridge.documentStartScript(POST)) + config.documentStartScripts,
            devTools = config.devTools,
            userAgentSuffix = config.userAgentSuffix,
            runtimeDirectory = config.runtimeDirectory,
        )
        view.native = requireNotNull(backend.create(parentHandle, settings, view)) {
            "$parentHandle is not a window: the host is made with the window's NativeViews.parentHandle"
        }
        return view
    }

    internal companion object {
        /** How the bridge script hands a string to the host: WebView2's WebMessageReceived. */
        const val POST = "s => window.chrome.webview.postMessage(s)"
    }
}

internal class WindowsWebView(
    private val config: WebViewConfig,
    private val listener: WebViewListener,
) : WebView, Win32WebViewSink {
    var native: Win32WebViewNative? = null
    private val origins = WebViewOrigins(config.schemes.keys)
    private var ready = false
    private var destroyed = false
    private var hostHandle = 0L
    private var nextScript = 0L
    private val scripts = mutableMapOf<Long, (Result<String>) -> Unit>()

    /** The custom-scheme requests the C still waits on, by id. */
    private val requests = mutableMapOf<Long, WebResourceRequest>()

    override val handle: Long get() = if (ready) hostHandle else 0L

    override fun event(event: Win32WebViewEvent) {
        if (destroyed) return
        when (event.kind) {
            Win32WebViewEvent.READY -> {
                hostHandle = event.handle
                ready = true
                listener.onReady(this)
                when {
                    config.url != null -> loadUrl(config.url!!)
                    config.html != null -> loadHtml(config.html!!, config.baseUrl)
                }
            }
            Win32WebViewEvent.FAILED -> listener.onFailed(event.text ?: "WebView2 failed")
            Win32WebViewEvent.NEW_WINDOW -> listener.onNewWindowRequested(event.url ?: "")
            Win32WebViewEvent.LOAD_FINISHED -> listener.onLoadFinished(event.url ?: "", event.success)
            Win32WebViewEvent.TITLE_CHANGED -> listener.onTitleChanged(event.text ?: "")
            Win32WebViewEvent.BRIDGE -> bridge(event.url, event.text ?: return)
            Win32WebViewEvent.FOCUS_LEAVING ->
                listener.onFocusLeaving(if (event.success) WebFocusDirection.Next else WebFocusDirection.Previous)
            Win32WebViewEvent.PROCESS_GONE -> listener.onProcessGone(event.text ?: "a WebView2 process ended")
            Win32WebViewEvent.RESOURCE -> resource(event)
            Win32WebViewEvent.RESOURCE_CANCELLED -> requests.remove(event.id)?.onCancelled?.invoke()
            Win32WebViewEvent.RESOURCE_DONE -> requests.remove(event.id)
            Win32WebViewEvent.SCRIPT_RESULT -> scripts.remove(event.id)?.invoke(
                if (event.success) Result.success(event.text ?: "null")
                else Result.failure(IllegalStateException(event.text ?: "the script failed")),
            )
        }
    }

    override fun navigationStarting(url: String, mainFrame: Boolean, userInitiated: Boolean): Boolean =
        destroyed || listener.onNavigationStarting(url, mainFrame, userInitiated) == NavigationDecision.Allow

    private fun bridge(url: String?, raw: String) {
        when (val message = BridgeMessage.parse(raw)) {
            // Title and focus are any page's; a message only the application's own page's.
            is BridgeMessage.Title -> listener.onTitleChanged(message.title)
            is BridgeMessage.FocusLeaving -> listener.onFocusLeaving(message.direction)
            is BridgeMessage.Message -> if (origins.isOwn(url)) listener.onMessage(message.json)
            null -> Unit
        }
    }

    private fun resource(event: Win32WebViewEvent) {
        val view = native ?: return
        val url = event.url ?: ""
        val scheme = url.substringBefore(':').lowercase()
        val handler = config.schemes[scheme]
        if (handler == null) {
            view.fail(event.id)
            return
        }
        val request = WebResourceRequest(
            url = url,
            method = event.method ?: "GET",
            headers = parseHeaders(event.headers),
            body = event.body,
        )
        requests[event.id] = request
        val id = event.id
        handler.handle(
            request,
            object : WebResourceReply {
                // The C takes the answer from any thread, once, and drops it after a cancel.
                override fun respond(status: Int, headers: Map<String, String>, body: ByteArray) =
                    view.respond(id, status, formatHeaders(headers), body)

                override fun fail() = view.fail(id)
            },
        )
    }

    override fun loadUrl(url: String) {
        val view = native?.takeIf { ready } ?: return
        origins.loadedByApplication(url)
        view.navigate(url)
    }

    override fun loadHtml(html: String, baseUrl: String?) {
        val view = native?.takeIf { ready } ?: return
        origins.loadedByApplication(baseUrl)
        view.loadHtml(html, baseUrl)
    }

    override fun reload() {
        native?.takeIf { ready }?.reload()
    }

    override fun stop() {
        native?.takeIf { ready }?.stop()
    }

    override fun goBack() {
        native?.takeIf { ready }?.goBack()
    }

    override fun goForward() {
        native?.takeIf { ready }?.goForward()
    }

    override fun evaluateJavaScript(script: String, onResult: (Result<String>) -> Unit) {
        val view = native?.takeIf { ready } ?: return
        val id = ++nextScript
        scripts[id] = onResult
        view.evaluate(script, id)
    }

    override fun postMessage(json: String) {
        val view = native?.takeIf { ready } ?: return
        if (!origins.isOwn(view.source())) return
        view.evaluate(WebViewBridge.deliverScript(json), 0)
    }

    override fun setZoom(factor: Double) {
        native?.takeIf { ready }?.setZoom(factor)
    }

    override fun focus(direction: WebFocusDirection) {
        native?.takeIf { ready }?.focus(
            when (direction) {
                WebFocusDirection.Programmatic -> 0
                WebFocusDirection.Next -> 1
                WebFocusDirection.Previous -> 2
            },
        )
    }

    override fun destroy() {
        val view = native ?: return
        // Requests still waiting are cancelled by the C, and reported here, before it returns.
        view.destroy()
        destroyed = true
        ready = false
        native = null
        scripts.clear()
        requests.clear()
    }
}

/** "Name: value" lines joined by "\n", as the C writes them, to a map; a repeated name keeps its last value. */
internal fun parseHeaders(lines: String?): Map<String, String> {
    if (lines.isNullOrEmpty()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (line in lines.split('\n')) {
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        out[line.substring(0, colon).trim()] = line.substring(colon + 1).trim()
    }
    return out
}

/** A header map to the C's lines; a name or value with a line break in it is dropped, so no header is made up. */
internal fun formatHeaders(headers: Map<String, String>): String =
    headers.entries
        .filter { (k, v) -> k.isNotEmpty() && ':' !in k && k.none { it == '\n' || it == '\r' } && v.none { it == '\n' || it == '\r' } }
        .joinToString("\n") { (k, v) -> "$k: $v" }
