package org.thisisthepy.compose.window.graalvm.webview

import org.thisisthepy.compose.window.NativeWebViewEvent

/**
 * Where the fields of `dxc_webview.h`'s three structs sit, which the native image reads and
 * writes by offset. The header states the same numbers in static assertions that every
 * backend's compiler checks, and the workflow compares the two.
 */
object WebViewLayout {
    const val EVENT_KIND = 0
    const val EVENT_SUCCESS = 4
    const val EVENT_ID = 8
    const val EVENT_HANDLE = 16
    const val EVENT_TAG = 24
    const val EVENT_URL = 32
    const val EVENT_TEXT = 40
    const val EVENT_METHOD = 48
    const val EVENT_HEADERS = 56
    const val EVENT_BODY = 64
    const val EVENT_BODY_LENGTH = 72
    const val EVENT_SIZE = 80

    const val CALLBACKS_USER = 0
    const val CALLBACKS_TAG = 8
    const val CALLBACKS_EVENT = 16
    const val CALLBACKS_NAVIGATION = 24
    const val CALLBACKS_SIZE = 32

    const val CONFIG_PROFILE = 0
    const val CONFIG_SCHEMES = 8
    const val CONFIG_SCHEME_COUNT = 16
    const val CONFIG_SCRIPTS = 24
    const val CONFIG_SCRIPT_COUNT = 32
    const val CONFIG_DEV_TOOLS = 36
    const val CONFIG_USER_AGENT_SUFFIX = 40
    const val CONFIG_RUNTIME_DIRECTORY = 48
    const val CONFIG_SIZE = 56
}

/** What a `dxc_webview_event` holds, as the native image reads it out of C memory. */
interface EventFields {
    fun int(offset: Int): Int

    fun long(offset: Int): Long

    /** The NUL-terminated UTF-8 string a pointer at [offset] names, or null for NULL. */
    fun string(offset: Int): String?

    /** [length] bytes from the pointer at [offset], or null for NULL. */
    fun bytes(offset: Int, length: Int): ByteArray?
}

/** The event common's layer reads, from a `dxc_webview_event`. */
fun readWebViewEvent(fields: EventFields): NativeWebViewEvent {
    val length = fields.long(WebViewLayout.EVENT_BODY_LENGTH)
    return NativeWebViewEvent(
        kind = fields.int(WebViewLayout.EVENT_KIND),
        success = fields.int(WebViewLayout.EVENT_SUCCESS) != 0,
        id = fields.long(WebViewLayout.EVENT_ID),
        handle = fields.long(WebViewLayout.EVENT_HANDLE),
        url = fields.string(WebViewLayout.EVENT_URL),
        text = fields.string(WebViewLayout.EVENT_TEXT),
        method = fields.string(WebViewLayout.EVENT_METHOD),
        headers = fields.string(WebViewLayout.EVENT_HEADERS),
        body = if (length > 0) fields.bytes(WebViewLayout.EVENT_BODY, length.toInt()) else null,
    )
}

/**
 * How the bridge script hands a string to the host on [osName]: WebView2's on Windows, WebKit's
 * script message handler elsewhere (WKWebView, WebKitGTK).
 */
fun bridgePostFor(osName: String): String =
    if (osName.startsWith("Windows", ignoreCase = true)) {
        "s => window.chrome.webview.postMessage(s)"
    } else {
        "s => window.webkit.messageHandlers.darkpyonix.postMessage(s)"
    }
