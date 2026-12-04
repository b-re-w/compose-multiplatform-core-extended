package org.thisisthepy.compose.window.android.webview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `evaluateJavascript` answers a thrown error as "null", so the host wraps every script to bring
 * the error back as a marked value. The WebView itself runs in the probe app (android-webview-probe).
 */
class AndroidScriptsTest {
    @Test
    fun a_script_is_wrapped_so_its_completion_value_still_comes_back() {
        val wrapped = scriptReportingErrors("1+1")
        assertTrue(wrapped.startsWith("try {\n1+1\n}"), wrapped)
        assertTrue("catch (e)" in wrapped)
    }

    @Test
    fun a_caught_error_is_read_back_and_a_value_is_not_one() {
        assertEquals("Error: no", caughtError("{\"$ERROR_MARK\":\"Error: no\"}"))
        assertNull(caughtError("2"))
        assertNull(caughtError("{\"a\":1}"))
        assertNull(caughtError(null))
    }

    @Test
    fun every_status_has_a_reason_phrase() {
        assertEquals("OK", reasonPhrase(200))
        assertEquals("Not Found", reasonPhrase(404))
        assertEquals("Status 299", reasonPhrase(299))
    }
}

/** A custom scheme served from its https host and every URL turned back (SchemeHosts). */
class SchemeHostsTest {
    private val hosts = SchemeHosts(setOf("app", "ember-ide"))

    @Test
    fun a_custom_scheme_url_is_its_https_host_to_the_webview() {
        assertEquals("https://probe.app.localhost/index.html?q=1#f", hosts.toWebView("app://probe/index.html?q=1#f"))
        assertEquals("https://probe.app.localhost/", hosts.toWebView("app://probe"))
        assertEquals("https://app.localhost/x", hosts.toWebView("app:///x"))
        assertEquals("https://a.b.ember-ide.localhost/", hosts.toWebView("ember-ide://a.b/"))
        assertEquals("https://example.com/", hosts.toWebView("https://example.com/"))
        assertEquals("other://x/", hosts.toWebView("other://x/"))
    }

    @Test
    fun what_the_webview_reports_is_turned_back() {
        for (url in listOf("app://probe/index.html?q=1#f", "app://probe/", "app:///x", "ember-ide://a.b/")) {
            assertEquals(url, hosts.fromWebView(hosts.toWebView(url)), url)
        }
        assertEquals("app://probe", hosts.fromWebView("https://probe.app.localhost"), "an origin has no path")
        assertEquals("https://example.com/", hosts.fromWebView("https://example.com/"))
        assertEquals("https://x.other.localhost/", hosts.fromWebView("https://x.other.localhost/"))
        assertEquals("app", hosts.schemeOf("https://probe.app.localhost/slow"))
        assertNull(hosts.schemeOf("https://example.com/"))
    }
}

/**
 * A new window's URL is the first one its throwaway WebView is asked to load (window.open and a
 * script's target=_blank leave hitTestResult empty). The WebView itself runs in the probe app.
 */
class PopupUrlTest {
    @Test
    fun the_first_real_url_is_taken_once() {
        val first = PopupUrl()
        assertNull(first.take(null))
        assertNull(first.take(""))
        assertNull(first.take("about:blank"), "the blank page a popup starts on is not its URL")
        assertEquals("https://example.test/x", first.take("https://example.test/x"))
        assertNull(first.take("https://example.test/x"), "onPageStarted after shouldOverrideUrlLoading")
        assertNull(first.take("https://example.test/y"))
    }

    @Test
    fun nothing_is_taken_until_a_real_url() {
        val first = PopupUrl()
        assertTrue(!first.taken)
        first.take("about:blank")
        assertTrue(!first.taken, "a bare window.open() never takes one")
        first.take("https://example.test/x")
        assertTrue(first.taken)
    }
}

/** The host's throwaway popup WebViews: each destroyed once, by itself or with the host. */
class ThrowawaysTest {
    @Test
    fun one_dropped_is_destroyed_once_and_the_rest_with_the_host() {
        val destroyed = mutableListOf<String>()
        val popups = Throwaways<String> { destroyed += it }
        popups.add("a")
        popups.add("b")
        popups.add("c")
        assertTrue("a" in popups)
        popups.drop("a")
        popups.drop("a")
        assertEquals(listOf("a"), destroyed, "dropped twice, destroyed once")
        assertTrue("a" !in popups)
        popups.dropAll()
        assertEquals(listOf("a", "b", "c"), destroyed)
        popups.drop("b")
        popups.dropAll()
        assertEquals(listOf("a", "b", "c"), destroyed, "nothing is destroyed twice")
    }
}
