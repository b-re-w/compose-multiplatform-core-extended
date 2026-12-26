package org.thisisthepy.compose.window.graalvm.webview

import org.thisisthepy.compose.window.NativeWebViewEvent
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * What the native image reads out of a `dxc_webview_event`, by the offsets dxc_webview.h asserts,
 * and how its bridge script posts on each system. The C side of the layout is checked by every
 * backend's compiler (the header's static assertions); the native calls run only in an image.
 */
class WebViewLayoutTest {
    /** An event laid out as C lays it out: ints, longs and pointers to strings and bytes, by offset. */
    private class Memory(
        private val ints: Map<Int, Int>,
        private val longs: Map<Int, Long>,
        private val strings: Map<Int, String>,
        private val body: ByteArray?,
    ) : EventFields {
        override fun int(offset: Int) = ints[offset] ?: 0
        override fun long(offset: Int) = longs[offset] ?: 0L
        override fun string(offset: Int) = strings[offset]
        override fun bytes(offset: Int, length: Int) = body?.copyOf(length)
    }

    @Test
    fun a_resource_event_is_read_field_for_field() {
        val memory = Memory(
            ints = mapOf(WebViewLayout.EVENT_KIND to NativeWebViewEvent.RESOURCE, WebViewLayout.EVENT_SUCCESS to 0),
            longs = mapOf(WebViewLayout.EVENT_ID to 7L, WebViewLayout.EVENT_TAG to 3L, WebViewLayout.EVENT_BODY_LENGTH to 3L),
            strings = mapOf(
                WebViewLayout.EVENT_URL to "app://x/data",
                WebViewLayout.EVENT_METHOD to "POST",
                WebViewLayout.EVENT_HEADERS to "Accept: */*",
            ),
            body = "q=1".encodeToByteArray(),
        )
        val event = readWebViewEvent(memory)
        assertEquals(NativeWebViewEvent.RESOURCE, event.kind)
        assertEquals(7L, event.id)
        assertEquals("app://x/data", event.url)
        assertEquals("POST", event.method)
        assertEquals("Accept: */*", event.headers)
        assertContentEquals("q=1".encodeToByteArray(), event.body)
        assertNull(event.text)
    }

    @Test
    fun a_ready_event_carries_its_handle_and_no_body() {
        val memory = Memory(
            ints = mapOf(WebViewLayout.EVENT_KIND to NativeWebViewEvent.READY, WebViewLayout.EVENT_SUCCESS to 1),
            longs = mapOf(WebViewLayout.EVENT_HANDLE to 0x1234L),
            strings = emptyMap(),
            body = null,
        )
        val event = readWebViewEvent(memory)
        assertEquals(0x1234L, event.handle)
        assertEquals(true, event.success)
        assertNull(event.body)
    }

    @Test
    fun the_layout_is_the_one_the_header_asserts() {
        // dxc_webview.h's DXC_WEBVIEW_LAYOUT lines state these numbers; the workflow compares them.
        assertEquals(listOf(8, 16, 24, 32, 40, 48, 56, 64, 72, 80), listOf(
            WebViewLayout.EVENT_ID, WebViewLayout.EVENT_HANDLE, WebViewLayout.EVENT_TAG, WebViewLayout.EVENT_URL,
            WebViewLayout.EVENT_TEXT, WebViewLayout.EVENT_METHOD, WebViewLayout.EVENT_HEADERS, WebViewLayout.EVENT_BODY,
            WebViewLayout.EVENT_BODY_LENGTH, WebViewLayout.EVENT_SIZE,
        ))
        assertEquals(listOf(8, 16, 24, 32), listOf(
            WebViewLayout.CALLBACKS_TAG, WebViewLayout.CALLBACKS_EVENT, WebViewLayout.CALLBACKS_NAVIGATION, WebViewLayout.CALLBACKS_SIZE,
        ))
        assertEquals(listOf(8, 16, 24, 32, 36, 40, 48, 56), listOf(
            WebViewLayout.CONFIG_SCHEMES, WebViewLayout.CONFIG_SCHEME_COUNT, WebViewLayout.CONFIG_SCRIPTS,
            WebViewLayout.CONFIG_SCRIPT_COUNT, WebViewLayout.CONFIG_DEV_TOOLS, WebViewLayout.CONFIG_USER_AGENT_SUFFIX,
            WebViewLayout.CONFIG_RUNTIME_DIRECTORY, WebViewLayout.CONFIG_SIZE,
        ))
    }

    @Test
    fun the_bridge_posts_through_each_systems_webview() {
        assertEquals("s => window.chrome.webview.postMessage(s)", bridgePostFor("Windows 11"))
        assertEquals("s => window.webkit.messageHandlers.darkpyonix.postMessage(s)", bridgePostFor("Mac OS X"))
        assertEquals("s => window.webkit.messageHandlers.darkpyonix.postMessage(s)", bridgePostFor("Linux"))
    }
}
