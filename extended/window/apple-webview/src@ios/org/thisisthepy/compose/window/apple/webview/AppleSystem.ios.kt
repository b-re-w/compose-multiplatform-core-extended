package org.thisisthepy.compose.window.apple.webview

import platform.WebKit.WKWebView

internal actual val SYSTEM_WITH_INSPECTABLE: Pair<Long, Long> = 16L to 4L

internal actual val SYSTEM_WITH_DATA_STORES: Pair<Long, Long> = 17L to 0L

internal actual fun takeKeyboard(view: WKWebView) {
    view.becomeFirstResponder()
}
