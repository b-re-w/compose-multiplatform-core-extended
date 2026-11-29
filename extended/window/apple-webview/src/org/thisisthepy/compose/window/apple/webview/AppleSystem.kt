package org.thisisthepy.compose.window.apple.webview

import platform.WebKit.WKWebView

/** The first system version where `WKWebView.isInspectable` exists (macOS 13.3, iOS 16.4). */
internal expect val SYSTEM_WITH_INSPECTABLE: Pair<Long, Long>

/** The first system version with a website data store per identifier (macOS 14, iOS 17). */
internal expect val SYSTEM_WITH_DATA_STORES: Pair<Long, Long>

/** Gives [view] the keyboard: its window's first responder on macOS, the first responder on iOS. */
internal expect fun takeKeyboard(view: WKWebView)
