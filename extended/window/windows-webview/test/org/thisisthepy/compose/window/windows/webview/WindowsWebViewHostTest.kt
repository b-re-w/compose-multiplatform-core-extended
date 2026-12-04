package org.thisisthepy.compose.window.windows.webview

import org.thisisthepy.compose.window.NavigationDecision
import org.thisisthepy.compose.window.WebFocusDirection
import org.thisisthepy.compose.window.WebResourceHandler
import org.thisisthepy.compose.window.WebResourceReply
import org.thisisthepy.compose.window.WebView
import org.thisisthepy.compose.window.WebViewAvailability
import org.thisisthepy.compose.window.WebViewConfig
import org.thisisthepy.compose.window.WebViewListener
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * [WindowsWebViewHost] over a backend that records what the C would be told and plays what it
 * would say. The C itself, against the WebView2 runtime, is c/test/win32_webview_probe.c.
 */
class WindowsWebViewHostTest {

    private class FakeNative : Win32WebViewNative {
        val calls = mutableListOf<String>()
        var source: String? = null

        override fun navigate(url: String) { calls += "navigate $url" }
        override fun loadHtml(html: String, baseUrl: String?) { calls += "html $baseUrl" }
        override fun reload() { calls += "reload" }
        override fun stop() { calls += "stop" }
        override fun goBack() { calls += "back" }
        override fun goForward() { calls += "forward" }
        override fun source(): String? = source
        override fun evaluate(script: String, id: Long) { calls += "evaluate $id $script" }
        override fun setZoom(factor: Double) { calls += "zoom $factor" }
        override fun focus(direction: Int) { calls += "focus $direction" }
        override fun respond(id: Long, status: Int, headers: String, body: ByteArray) {
            calls += "respond $id $status [$headers] ${body.decodeToString()}"
        }
        override fun fail(id: Long) { calls += "fail $id" }
        override fun destroy() { calls += "destroy" }
    }

    private class FakeBackend(val ok: Boolean = true) : Win32WebViewBackend {
        val native = FakeNative()
        var settings: Win32WebViewSettings? = null
        var sink: Win32WebViewSink? = null
        var parent = 0L

        override fun available() = ok to (if (ok) "131.0" else "the WebView2 runtime is not installed")

        override fun create(parent: Long, settings: Win32WebViewSettings, sink: Win32WebViewSink): Win32WebViewNative? {
            if (parent == 0L) return null
            this.parent = parent
            this.settings = settings
            this.sink = sink
            return native
        }
    }

    private class Heard : WebViewListener {
        val events = mutableListOf<String>()
        var ready: WebView? = null
        override fun onReady(view: WebView) { ready = view; events += "ready" }
        override fun onFailed(reason: String) { events += "failed $reason" }
        override fun onNavigationStarting(url: String, isMainFrame: Boolean, userInitiated: Boolean): NavigationDecision {
            events += "navigate $url $isMainFrame $userInitiated"
            return if (url.endsWith("/denied")) NavigationDecision.Deny else NavigationDecision.Allow
        }
        override fun onNewWindowRequested(url: String) { events += "new window $url" }
        override fun onLoadFinished(url: String, success: Boolean) { events += "loaded $url $success" }
        override fun onTitleChanged(title: String) { events += "title $title" }
        override fun onMessage(json: String) { events += "message $json" }
        override fun onFocusLeaving(direction: WebFocusDirection) { events += "leaving $direction" }
        override fun onProcessGone(reason: String) { events += "gone $reason" }
    }

    private val failing = WebResourceHandler { _, reply -> reply.fail() }

    private fun make(config: WebViewConfig): Triple<FakeBackend, WebView, Heard> {
        val backend = FakeBackend()
        val heard = Heard()
        val view = WindowsWebViewHost(0x1234, backend).create(config, heard)
        return Triple(backend, view, heard)
    }

    private fun FakeBackend.say(kind: Int, url: String? = null, text: String? = null, success: Boolean = false, id: Long = 0, handle: Long = 0) =
        sink!!.event(Win32WebViewEvent(kind, success = success, id = id, handle = handle, url = url, text = text))

    @Test
    fun availabilityIsTheRuntimes() {
        assertEquals(WebViewAvailability.Available, WindowsWebViewHost(1, FakeBackend(ok = true)).availability)
        assertEquals(
            WebViewAvailability.Unavailable("the WebView2 runtime is not installed"),
            WindowsWebViewHost(1, FakeBackend(ok = false)).availability,
        )
    }

    @Test
    fun theViewIsMadeInTheParentWithTheBridgeScriptFirst() {
        val (backend, _, _) = make(WebViewConfig(url = "app://x/", schemes = mapOf("app" to failing), documentStartScripts = listOf("mine()"), userAgentSuffix = "Ember/1", devTools = true, runtimeDirectory = "C:\\apps\\ember\\webview2"))
        assertEquals(0x1234, backend.parent)
        val settings = backend.settings!!
        assertEquals(listOf("app"), settings.schemes)
        assertEquals(2, settings.scripts.size)
        assertTrue("window.chrome.webview.postMessage(s)" in settings.scripts[0])
        assertEquals("mine()", settings.scripts[1])
        assertEquals("Ember/1", settings.userAgentSuffix)
        assertEquals("C:\\apps\\ember\\webview2", settings.runtimeDirectory)
        assertTrue(settings.devTools)
        assertFailsWith<IllegalArgumentException> { WindowsWebViewHost(0, FakeBackend()).create(WebViewConfig(), Heard()) }
    }

    @Test
    fun nothingIsCalledBeforeReadyAndTheFirstPageLoadsAfterIt() {
        val (backend, view, heard) = make(WebViewConfig(url = "app://x/index.html", schemes = mapOf("app" to failing)))
        view.loadUrl("app://x/early")
        view.evaluateJavaScript("1") { }
        assertEquals(0L, view.handle)
        assertEquals(emptyList(), backend.native.calls)
        backend.say(Win32WebViewEvent.READY, handle = 0x99)
        assertEquals(0x99L, view.handle)
        assertSame(view, heard.ready)
        assertEquals(listOf("navigate app://x/index.html"), backend.native.calls)
    }

    @Test
    fun eventsReachTheListener() {
        val (backend, _, heard) = make(WebViewConfig())
        backend.say(Win32WebViewEvent.READY, handle = 1)
        backend.say(Win32WebViewEvent.LOAD_FINISHED, url = "https://a.example/", success = true)
        backend.say(Win32WebViewEvent.TITLE_CHANGED, text = "A")
        backend.say(Win32WebViewEvent.NEW_WINDOW, url = "https://b.example/")
        backend.say(Win32WebViewEvent.PROCESS_GONE, text = "the web content process ended")
        assertEquals(
            listOf("ready", "loaded https://a.example/ true", "title A", "new window https://b.example/", "gone the web content process ended"),
            heard.events,
        )
        assertEquals(true, backend.sink!!.navigationStarting("https://a.example/next", mainFrame = true, userInitiated = true))
        assertEquals(false, backend.sink!!.navigationStarting("https://a.example/denied", mainFrame = false, userInitiated = false))
        assertTrue("navigate https://a.example/denied false false" in heard.events)
    }

    @Test
    fun aMessageIsTakenOnlyFromTheApplicationsOwnPageButFocusAndTitleFromAny() {
        val (backend, view, heard) = make(WebViewConfig(url = "https://ide.local/", schemes = mapOf("app" to failing)))
        backend.say(Win32WebViewEvent.READY, handle = 1)
        backend.say(Win32WebViewEvent.BRIDGE, url = "https://ide.local/workbench", text = "m{\"a\":1}")
        backend.say(Win32WebViewEvent.BRIDGE, url = "app://x/page", text = "m2")
        backend.say(Win32WebViewEvent.BRIDGE, url = "https://elsewhere.example/", text = "m3")
        backend.say(Win32WebViewEvent.BRIDGE, url = "https://elsewhere.example/", text = "fnext")
        backend.say(Win32WebViewEvent.BRIDGE, url = "https://elsewhere.example/", text = "garbage")
        assertEquals(listOf("ready", "message {\"a\":1}", "message 2", "leaving Next"), heard.events)

        // Host → page: only to a page that is the application's own.
        backend.native.source = "https://elsewhere.example/"
        view.postMessage("{\"secret\":1}")
        assertTrue(backend.native.calls.none { it.startsWith("evaluate 0") })
        backend.native.source = "https://ide.local/workbench"
        view.postMessage("{\"n\":1}")
        assertEquals("evaluate 0 window.darkpyonix && window.darkpyonix.__receive(\"{\\\"n\\\":1}\");", backend.native.calls.last())
    }

    @Test
    fun scriptResultsComeBackByTheirId() {
        val (backend, view, _) = make(WebViewConfig())
        backend.say(Win32WebViewEvent.READY, handle = 1)
        val results = mutableListOf<Result<String>>()
        view.evaluateJavaScript("1+1") { results += it }
        view.evaluateJavaScript("throw 1") { results += it }
        assertEquals(listOf("evaluate 1 1+1", "evaluate 2 throw 1"), backend.native.calls)
        backend.say(Win32WebViewEvent.SCRIPT_RESULT, id = 2, text = "Uncaught 1")
        backend.say(Win32WebViewEvent.SCRIPT_RESULT, id = 1, text = "2", success = true)
        backend.say(Win32WebViewEvent.SCRIPT_RESULT, id = 1, text = "again", success = true)
        assertEquals(2, results.size)
        assertEquals("Uncaught 1", results[0].exceptionOrNull()?.message)
        assertEquals("2", results[1].getOrNull())
    }

    @Test
    fun aCustomSchemeRequestGoesToItsHandlerWhichAnswersThroughTheC() {
        var kept: WebResourceReply? = null
        var asked: String? = null
        var cancelled = 0
        val handler = WebResourceHandler { request, reply ->
            asked = "${request.method} ${request.url} ${request.headers} ${request.body?.decodeToString()}"
            request.onCancelled = { cancelled++ }
            kept = reply
        }
        val (backend, _, _) = make(WebViewConfig(schemes = mapOf("app" to handler)))
        backend.say(Win32WebViewEvent.READY, handle = 1)
        backend.sink!!.event(
            Win32WebViewEvent(
                Win32WebViewEvent.RESOURCE, id = 7, url = "app://x/data", method = "POST",
                headers = "Accept: */*\nX-Thing: a: b", body = "q=1".encodeToByteArray(),
            ),
        )
        assertEquals("POST app://x/data {Accept=*/*, X-Thing=a: b} q=1", asked)
        kept!!.respond(200, mapOf("Content-Type" to "text/plain", "Bad\nName" to "x", "X-Evil" to "a\r\nSet-Cookie: s"), "ok".encodeToByteArray())
        assertEquals("respond 7 200 [Content-Type: text/plain] ok", backend.native.calls.last())
        backend.say(Win32WebViewEvent.RESOURCE_DONE, id = 7)
        backend.say(Win32WebViewEvent.RESOURCE_CANCELLED, id = 7)
        assertEquals(0, cancelled, "a request answered and done is not cancelled")

        // One the page gives up on hears it once.
        backend.sink!!.event(Win32WebViewEvent(Win32WebViewEvent.RESOURCE, id = 8, url = "app://x/slow", method = "GET"))
        backend.say(Win32WebViewEvent.RESOURCE_CANCELLED, id = 8)
        backend.say(Win32WebViewEvent.RESOURCE_CANCELLED, id = 8)
        assertEquals(1, cancelled)

        // A scheme with no handler (a base URL's document the C did not answer) fails at once.
        backend.sink!!.event(Win32WebViewEvent(Win32WebViewEvent.RESOURCE, id = 9, url = "https://x.example/", method = "GET"))
        assertEquals("fail 9", backend.native.calls.last())
    }

    @Test
    fun focusAndZoomGoToTheC() {
        val (backend, view, _) = make(WebViewConfig())
        backend.say(Win32WebViewEvent.READY, handle = 1)
        view.focus(WebFocusDirection.Next)
        view.focus(WebFocusDirection.Previous)
        view.focus()
        view.setZoom(1.25)
        assertEquals(listOf("focus 1", "focus 2", "focus 0", "zoom 1.25"), backend.native.calls)
    }

    @Test
    fun aDestroyedViewIsDeafAndHasNoHandle() {
        val (backend, view, heard) = make(WebViewConfig())
        backend.say(Win32WebViewEvent.READY, handle = 1)
        view.destroy()
        view.destroy()
        assertEquals(listOf("destroy"), backend.native.calls)
        assertEquals(0L, view.handle)
        backend.say(Win32WebViewEvent.TITLE_CHANGED, text = "late")
        view.loadUrl("app://x/")
        assertEquals(listOf("ready"), heard.events)
    }

    @Test
    fun headersCrossTheCAsLines() {
        assertEquals(mapOf("A" to "1", "B" to "x: y"), parseHeaders("A: 1\nB: x: y\nnot a header\n"))
        assertEquals(emptyMap(), parseHeaders(null))
        assertEquals("A: 1\nB: 2", formatHeaders(linkedMapOf("A" to "1", "B" to "2")))
        assertEquals("", formatHeaders(mapOf("A:B" to "1", "C" to "x\ny")))
        assertNull(parseHeaders("").entries.firstOrNull())
    }
}
