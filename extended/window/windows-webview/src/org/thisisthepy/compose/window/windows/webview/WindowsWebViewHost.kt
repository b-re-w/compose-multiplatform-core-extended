package org.thisisthepy.compose.window.windows.webview

import org.thisisthepy.compose.window.NativeWebViewBackend
import org.thisisthepy.compose.window.NativeWebViewHost

/**
 * The [org.thisisthepy.compose.window.WebViewHost] of a Win32 window: WebView2, each view in a
 * child window of its own made against [parentHandle] (the window's HWND,
 * `NativeViews.parentHandle`), which is the handle `NativeViews.attach` takes. Everything above
 * the C is common's [NativeWebViewHost].
 */
class WindowsWebViewHost internal constructor(parentHandle: Long, backend: NativeWebViewBackend) :
    NativeWebViewHost(parentHandle, backend, POST) {
    constructor(parentHandle: Long) : this(parentHandle, Win32CWebViewBackend)

    internal companion object {
        /** How the bridge script hands a string to the host: WebView2's WebMessageReceived. */
        const val POST = "s => window.chrome.webview.postMessage(s)"
    }
}
