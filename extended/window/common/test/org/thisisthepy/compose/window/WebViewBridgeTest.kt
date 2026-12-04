package org.thisisthepy.compose.window

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The webview host's common part (extended/window/docs/webview-host.md): what the page's script
 * sends, whose page the bridge talks to, and how one custom-scheme request is answered.
 */
class WebViewBridgeTest {

    @Test
    fun thePagesMessagesAreTaggedAndAnythingElseIsDropped() {
        assertEquals(BridgeMessage.Message("{\"a\":1}"), BridgeMessage.parse("m{\"a\":1}"))
        assertEquals(BridgeMessage.Message("null"), BridgeMessage.parse("mnull"))
        assertEquals(BridgeMessage.FocusLeaving(WebFocusDirection.Next), BridgeMessage.parse("fnext"))
        assertEquals(BridgeMessage.FocusLeaving(WebFocusDirection.Previous), BridgeMessage.parse("fprevious"))
        assertEquals(BridgeMessage.Title("A page"), BridgeMessage.parse("tA page"))
        assertEquals(BridgeMessage.Title(""), BridgeMessage.parse("t"))
        assertNull(BridgeMessage.parse("fsideways"))
        assertNull(BridgeMessage.parse(""))
        assertNull(BridgeMessage.parse("{\"a\":1}"))
    }

    @Test
    fun aStringLiteralCannotEndTheScriptItIsIn() {
        assertEquals("\"plain\"", WebViewBridge.jsStringLiteral("plain"))
        assertEquals("\"a\\\"b\\\\c\\nd\"", WebViewBridge.jsStringLiteral("a\"b\\c\nd"))
        // </script> and the two line separators JavaScript reads as line ends.
        assertEquals("\"\\u003c/script\\u003e\\u2028\\u2029\\u0001\"", WebViewBridge.jsStringLiteral("</script>\u2028\u2029\u0001"))
    }

    @Test
    fun deliveringPassesTheJsonAsOneStringTheScriptParses() {
        assertEquals(
            "window.darkpyonix && window.darkpyonix.__receive(\"{\\\"x\\\":\\\"1);alert(1)//\\\"}\");",
            WebViewBridge.deliverScript("{\"x\":\"1);alert(1)//\"}"),
        )
    }

    @Test
    fun theDocumentStartScriptPostsThroughTheBackendsFunction() {
        val script = WebViewBridge.documentStartScript("s => native(s)")
        assertTrue("const post = (s => native(s));" in script)
        assertTrue("Object.defineProperty(window, 'darkpyonix'" in script)
        assertTrue("if (false) {" in script)
        assertTrue("if (true) {" in WebViewBridge.documentStartScript("s => native(s)", reportTitle = true))
        assertNull(WebViewBridge.focusScript(WebFocusDirection.Programmatic))
        assertEquals("window.darkpyonix && window.darkpyonix.__focus(true);", WebViewBridge.focusScript(WebFocusDirection.Previous))
    }

    @Test
    fun anOriginIsSchemeHostAndPortWithoutTheDefaultPort() {
        assertEquals("https://example.com", WebViewOrigins.originOf("https://Example.com:443/a?b#c"))
        assertEquals("http://example.com:8080", WebViewOrigins.originOf("http://user:pw@example.com:8080"))
        assertEquals("app://ember", WebViewOrigins.originOf("app://ember/index.html"))
        assertNull(WebViewOrigins.originOf("about:blank"))
        assertNull(WebViewOrigins.originOf("data:text/html,hi"))
        assertNull(WebViewOrigins.originOf("file:///tmp/a.html"))
        assertNull(WebViewOrigins.originOf(null))
    }

    @Test
    fun thePagesTheApplicationLoadedAreItsOwnAndThoseItNavigatedToAreNot() {
        val origins = WebViewOrigins(schemes = setOf("app"))
        assertTrue(origins.isOwn("app://anything/page"))
        assertFalse(origins.isOwn("https://vscode.local/"))
        origins.loadedByApplication("https://vscode.local:443/workbench")
        assertTrue(origins.isOwn("https://vscode.local/other"))
        assertFalse(origins.isOwn("https://vscode.local:8443/"))
        assertFalse(origins.isOwn("https://elsewhere.example/"))
        assertFalse(origins.isOwn("about:blank"))
    }

    @Test
    fun aRequestTakesItsFirstAnswerOnly() {
        val answers = mutableListOf<String>()
        val exchange = WebResourceExchange(
            WebResourceRequest("app://x/a", "GET", emptyMap(), null),
            respond = { status, _, body -> answers += "$status ${body.decodeToString()}" },
            fail = { answers += "fail" },
        )
        exchange.respond(200, emptyMap(), "one".encodeToByteArray())
        exchange.respond(200, emptyMap(), "two".encodeToByteArray())
        exchange.fail()
        assertEquals(listOf("200 one"), answers)
        assertTrue(exchange.isSettled)
    }

    @Test
    fun aRequestThePageGaveUpOnHearsItOnceAndDropsItsAnswer() {
        val answers = mutableListOf<String>()
        val request = WebResourceRequest("app://x/a", "GET", emptyMap(), null)
        var cancelled = 0
        request.onCancelled = { cancelled++ }
        val exchange = WebResourceExchange(request, respond = { _, _, _ -> answers += "respond" }, fail = { answers += "fail" })
        exchange.cancel()
        exchange.cancel()
        exchange.respond(200, emptyMap(), ByteArray(0))
        assertEquals(1, cancelled)
        assertEquals(emptyList(), answers)
    }

    @Test
    fun onlyACustomSchemeCanBeAnswered() {
        assertTrue(isCustomScheme("app"))
        assertTrue(isCustomScheme("ember-ide"))
        assertFalse(isCustomScheme("https"))
        assertFalse(isCustomScheme("file"))
        assertFalse(isCustomScheme("App"))
        assertFalse(isCustomScheme("1app"))
        assertFalse(isCustomScheme(""))
        assertFailsWith<IllegalArgumentException> { WebViewConfig(schemes = mapOf("http" to WebResourceHandler { _, r -> r.fail() })) }
        assertFailsWith<IllegalArgumentException> { WebViewConfig(url = "app://x/", html = "<p>") }
    }
}
