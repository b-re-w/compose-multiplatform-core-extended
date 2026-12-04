package org.thisisthepy.compose.window.apple.webview

import platform.WebKit.WKWebView

internal actual val SYSTEM_WITH_INSPECTABLE: Pair<Long, Long> = 13L to 3L

internal actual val SYSTEM_WITH_DATA_STORES: Pair<Long, Long> = 14L to 0L

internal actual fun takeKeyboard(view: WKWebView) {
    view.window?.makeFirstResponder(view)
}
