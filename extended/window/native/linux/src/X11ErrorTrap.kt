@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.linux

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.invoke
import kotlinx.cinterop.pointed
import kotlinx.cinterop.staticCFunction
import x11.Display
import x11.XErrorEvent
import x11.XErrorHandler
import x11.XSetErrorHandler
import x11.XSync

/** An X error heard inside [X11ErrorTrap.trap]: its code (`BadWindow`, `BadMatch`, ...) and the resource it names. */
internal class X11Error(val code: Int, val resource: ULong)

/**
 * Keeps an X error from ending the process while requests that may fail are made.
 *
 * Xlib's default error handler exits on the first error, and a native view is a window of the
 * caller's, which the caller may destroy at any moment: any request on it can then fail with
 * `BadWindow`. Those requests run inside [trap], which hears their errors instead. Every other
 * error still goes to the handler that was there before, as it always did.
 *
 * Xlib has one error handler for the whole process, so it is installed once, by the first
 * connection that opens. Everything runs on the thread that pumps, as the connection does.
 */
internal object X11ErrorTrap {
    private var installed = false
    private var previous: XErrorHandler? = null
    private var trapping = false
    private val heard = ArrayList<X11Error>()

    fun install() {
        if (installed) return
        installed = true
        previous = XSetErrorHandler(
            staticCFunction { display: CPointer<Display>?, error: CPointer<XErrorEvent>? -> X11ErrorTrap.onError(display, error) },
        )
    }

    /**
     * Runs [body], and answers the errors its requests caused. The queue is synced first, so an
     * error of an earlier request is not taken for one of these, and again after, so every error
     * of these has arrived before the trap ends. A trap inside a trap is part of the outer one,
     * which answers for both.
     */
    fun trap(display: CPointer<Display>, body: () -> Unit): List<X11Error> {
        if (trapping) {
            body()
            return emptyList()
        }
        XSync(display, 0)
        heard.clear()
        trapping = true
        try {
            body()
            XSync(display, 0)
        } finally {
            trapping = false
        }
        return heard.toList()
    }

    // Internal rather than private: the C callback above reaches it from outside the object.
    internal fun onError(display: CPointer<Display>?, error: CPointer<XErrorEvent>?): Int {
        if (!trapping || error == null) return previous?.invoke(display, error) ?: 0
        val event = error.pointed
        heard += X11Error(event.error_code.toInt(), event.resourceid)
        return 0
    }
}
