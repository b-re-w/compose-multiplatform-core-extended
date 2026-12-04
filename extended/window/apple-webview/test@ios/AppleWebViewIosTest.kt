package org.thisisthepy.compose.window.apple.webview

import org.thisisthepy.compose.window.NavigationDecision
import org.thisisthepy.compose.window.WebFocusDirection
import org.thisisthepy.compose.window.WebResourceHandler
import org.thisisthepy.compose.window.WebView
import org.thisisthepy.compose.window.WebViewAvailability
import org.thisisthepy.compose.window.WebViewConfig
import org.thisisthepy.compose.window.WebViewListener
import kotlinx.cinterop.CPointed
import kotlinx.cinterop.interpretObjCPointerOrNull
import kotlinx.cinterop.toCPointer
import platform.Foundation.NSClassFromString
import platform.Foundation.NSDate
import platform.Foundation.NSDefaultRunLoopMode
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSRunLoop
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runMode
import platform.UIKit.UIView
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * The same WKWebView backend on iOS (docs/webview-host.md §6.5), on the simulator's WebKit: the
 * handle is a UIView, a page loads, scripts answer as JSON, messages go both ways, and a custom
 * scheme is answered from another thread. The macOS run of the same code is
 * AppleWebViewMacosTest.
 */
class AppleWebViewIosTest {
    private val views = mutableListOf<WebView>()

    @AfterTest
    fun close() {
        views.forEach { it.destroy() }
    }

    private class Heard : WebViewListener {
        val events = mutableListOf<String>()
        var ready: WebView? = null

        override fun onReady(view: WebView) {
            ready = view
            events += "ready"
        }

        override fun onLoadFinished(url: String, success: Boolean) {
            events += "loaded $url $success"
        }

        override fun onMessage(json: String) {
            events += "message $json"
        }

        override fun onFocusLeaving(direction: WebFocusDirection) {
            events += "leaving $direction"
        }

        override fun onFailed(reason: String) {
            events += "failed $reason"
        }

        override fun onProcessGone(reason: String) {
            events += "gone $reason"
        }

        override fun onNavigationStarting(url: String, isMainFrame: Boolean, userInitiated: Boolean): NavigationDecision {
            events += "starting $url"
            return super.onNavigationStarting(url, isMainFrame, userInitiated)
        }
    }

    private fun pumpUntil(what: String, seconds: Double = 30.0, heard: Heard? = null, done: () -> Boolean) {
        val start = TimeSource.Monotonic.markNow()
        while (!done()) {
            // What the view reported by then, such as a web content process that ended, says why.
            check(start.elapsedNow().inWholeMilliseconds < seconds * 1000) {
                "timed out waiting for $what" + (heard?.let { "; heard ${it.events}" } ?: "")
            }
            NSRunLoop.currentRunLoop.runMode(NSDefaultRunLoopMode, beforeDate = NSDate.dateWithTimeIntervalSinceNow(0.02))
        }
    }

    private fun open(config: WebViewConfig): Pair<WebView, Heard> {
        val heard = Heard()
        val view = AppleWebViewHost().create(config, heard)
        views += view
        assertEquals(0L, view.handle, "no handle before onReady")
        pumpUntil("onReady") { heard.ready != null }
        // The first page of a run also starts the simulator's web content process, which on a
        // simulator just booted took longer than 30 s (a second run: under a second).
        pumpUntil("the first page", seconds = 180.0, heard = heard) { heard.events.any { it.startsWith("loaded ") } }
        return view to heard
    }

    private fun WebView.eval(script: String): Result<String> {
        var result: Result<String>? = null
        evaluateJavaScript(script) { result = it }
        pumpUntil("the value of $script") { result != null }
        return result!!
    }

    private val noScheme = mapOf("app" to WebResourceHandler { _, reply -> reply.fail() })

    @Test
    fun the_handle_is_a_uiview_and_a_page_answers_scripts_as_json() {
        // Which simulator the test runs in, to read against the one the workflow booted.
        println("simulator: ${NSProcessInfo.processInfo.environment["SIMULATOR_UDID"]}")
        assertEquals(WebViewAvailability.Available, AppleWebViewHost().availability)
        val (view, heard) = open(WebViewConfig(html = "<!doctype html><title>T</title>", baseUrl = "app://test/", schemes = noScheme))
        val handle = interpretObjCPointerOrNull<UIView>(view.handle.toCPointer<CPointed>()!!.rawValue)
        assertNotNull(handle, "the handle is a UIView")
        // WKWebView is named only at run time: the module links no WebKit (#384).
        assertTrue(handle.isKindOfClass(NSClassFromString("WKWebView")), "the handle is the WKWebView")
        assertTrue("loaded app://test/ true" in heard.events, heard.events.toString())
        assertEquals("2", view.eval("1+1").getOrThrow())
        assertEquals("{\"a\":[1,\"x\"]}", view.eval("({a: [1, 'x']})").getOrThrow())
    }

    @Test
    fun messages_go_both_ways_through_the_shim() {
        val page = "<!doctype html><script>window.darkpyonix.addEventListener('message', e => " +
            "window.darkpyonix.postMessage({ echo: e.data }));</script>"
        val (view, heard) = open(WebViewConfig(html = page, baseUrl = "app://test/", schemes = noScheme))
        view.postMessage("{\"n\":5}")
        pumpUntil("the echo") { heard.events.any { it.startsWith("message ") } }
        assertEquals("message {\"echo\":{\"n\":5}}", heard.events.first { it.startsWith("message ") })
    }

    @Test
    fun a_custom_scheme_is_answered_later_from_another_thread() {
        val handler = WebResourceHandler { _, reply ->
            dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
                reply.respond(200, mapOf("Content-Type" to "text/html"), "<p id=p>served".encodeToByteArray())
            }
        }
        val (view, heard) = open(WebViewConfig(url = "app://test/index.html", schemes = mapOf("app" to handler)))
        assertTrue("loaded app://test/index.html true" in heard.events, heard.events.toString())
        assertEquals("\"served\"", view.eval("document.getElementById('p').textContent").getOrThrow())
    }
}
