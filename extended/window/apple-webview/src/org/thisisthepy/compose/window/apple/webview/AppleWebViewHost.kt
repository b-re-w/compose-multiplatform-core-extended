package org.thisisthepy.compose.window.apple.webview

import org.thisisthepy.compose.window.NativeWebViewBackend
import org.thisisthepy.compose.window.NativeWebViewHost

/**
 * The [org.thisisthepy.compose.window.WebViewHost] of macOS and iOS: a `WKWebView` from the
 * system's WebKit, which nothing ships (`apple_webview.m`). The view it makes is an `NSView` on
 * macOS and a `UIView` on iOS, placed with `NativeViews.attach` (macOS) or the renderer's native
 * view (iOS). Everything runs on the main thread, which pumps every window on both. Everything
 * above the Objective-C is common's [NativeWebViewHost].
 */
class AppleWebViewHost internal constructor(backend: NativeWebViewBackend) :
    NativeWebViewHost(parentHandle = 0, backend = backend, post = POST) {
    constructor() : this(AppleCWebViewBackend)

    internal companion object {
        /** How the bridge script hands a string to the host: WebKit's script message handler. */
        const val POST = "s => window.webkit.messageHandlers.darkpyonix.postMessage(s)"
    }
}
