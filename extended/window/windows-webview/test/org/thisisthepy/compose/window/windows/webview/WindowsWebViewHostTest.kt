package org.thisisthepy.compose.window.windows.webview

import org.thisisthepy.compose.window.NativeWebViewBackend
import org.thisisthepy.compose.window.NativeWebViewCalls
import org.thisisthepy.compose.window.NativeWebViewSettings
import org.thisisthepy.compose.window.NativeWebViewSink
import org.thisisthepy.compose.window.WebViewConfig
import org.thisisthepy.compose.window.WebViewListener
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The Windows host is common's NativeWebViewHost (NativeWebViewHostTest) with WebView2's way of
 * handing a string to the host in the bridge script. The C is c/test/win32_webview_probe.c.
 */
class WindowsWebViewHostTest {
    private class Recording : NativeWebViewBackend {
        var settings: NativeWebViewSettings? = null
        override fun available() = true to "131.0"
        override fun create(parent: Long, settings: NativeWebViewSettings, sink: NativeWebViewSink): NativeWebViewCalls? {
            this.settings = settings
            return null
        }
    }

    @Test
    fun the_bridge_script_posts_through_webview2() {
        val backend = Recording()
        // The recording backend makes no view, which the host reports as a caller's mistake.
        assertFailsWith<IllegalArgumentException> { WindowsWebViewHost(1, backend).create(WebViewConfig(), object : WebViewListener {}) }
        assertTrue("window.chrome.webview.postMessage(s)" in backend.settings!!.scripts[0])
    }
}
