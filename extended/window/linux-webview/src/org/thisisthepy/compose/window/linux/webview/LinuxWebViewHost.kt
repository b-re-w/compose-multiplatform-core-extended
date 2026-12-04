package org.thisisthepy.compose.window.linux.webview

import kotlinx.cinterop.IntVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import org.thisisthepy.compose.window.NativeWebViewBackend
import org.thisisthepy.compose.window.NativeWebViewHost
import org.thisisthepy.compose.window.linux.webview.c.dxc_webview_poll_fds
import org.thisisthepy.compose.window.linux.webview.c.dxc_webview_pump

/**
 * The [org.thisisthepy.compose.window.WebViewHost] of an X11 window: WebKitGTK 4.1, each view
 * in a GtkPlug whose X window is the handle `NativeViews.attach` takes. [parentHandle] is the
 * window's X window (`NativeViews.parentHandle`), named to the plug as its XEmbed embedder.
 *
 * GTK runs on the window's thread, in its loop: while a view lives, the loop waits on
 * [pollDescriptors] beside its own X connection and calls [pump] every turn. Everything above
 * the C is common's [NativeWebViewHost].
 */
class LinuxWebViewHost internal constructor(parentHandle: Long, backend: NativeWebViewBackend) :
    NativeWebViewHost(parentHandle, backend, POST) {
    constructor(parentHandle: Long) : this(parentHandle, X11CWebViewBackend)

    /** Runs what GTK has ready and returns; never waits. Callbacks of every view come from here. */
    fun pump() = dxc_webview_pump()

    /**
     * The file descriptors GTK waits on, for the window loop to wait on with its own, and the
     * longest it may wait in milliseconds (-1: no limit). Empty before the first view.
     */
    fun pollDescriptors(): Pair<IntArray, Int> = memScoped {
        val fds = allocArray<IntVar>(MAX_FDS)
        val timeout = alloc<IntVar>()
        val count = dxc_webview_poll_fds(fds, MAX_FDS, timeout.ptr)
        IntArray(count) { fds[it] } to timeout.value
    }

    internal companion object {
        /** How the bridge script hands a string to the host: WebKitGTK's script message handler. */
        const val POST = "s => window.webkit.messageHandlers.darkpyonix.postMessage(s)"
        private const val MAX_FDS = 32
    }
}
