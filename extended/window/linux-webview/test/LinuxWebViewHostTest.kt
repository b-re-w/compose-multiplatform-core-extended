package org.thisisthepy.compose.window.linux.webview

import org.thisisthepy.compose.window.NativeWebViewBackend
import org.thisisthepy.compose.window.NativeWebViewCalls
import org.thisisthepy.compose.window.NativeWebViewSettings
import org.thisisthepy.compose.window.NativeWebViewSink
import org.thisisthepy.compose.window.WebViewConfig
import org.thisisthepy.compose.window.WebViewListener
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The Linux host is common's NativeWebViewHost (NativeWebViewHostTest) with WebKitGTK's way of
 * handing a string to the host. The C against WebKitGTK is test/c/x11_webview_probe.c.
 */
class LinuxWebViewHostTest {
    private class Recording : NativeWebViewBackend {
        var settings: NativeWebViewSettings? = null
        override fun available() = true to "WebKitGTK 2.44"
        override fun create(parent: Long, settings: NativeWebViewSettings, sink: NativeWebViewSink): NativeWebViewCalls? {
            this.settings = settings
            return null
        }
    }

    @Test
    fun the_bridge_script_posts_through_webkitgtks_message_handler() {
        val backend = Recording()
        assertFailsWith<IllegalArgumentException> { LinuxWebViewHost(1, backend).create(WebViewConfig(), object : WebViewListener {}) }
        assertTrue("window.webkit.messageHandlers.darkpyonix.postMessage(s)" in backend.settings!!.scripts[0])
    }

    @Test
    fun before_gtk_is_open_there_is_nothing_to_wait_on_or_pump() {
        val host = LinuxWebViewHost(1, Recording())
        host.pump()
        assertEquals(0, host.pollDescriptors().first.size)
        assertEquals(-1, host.pollDescriptors().second)
    }
}
