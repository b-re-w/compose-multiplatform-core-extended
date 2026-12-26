@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
)

package org.thisisthepy.compose.window.macos

import kotlin.concurrent.AtomicInt
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import platform.AppKit.NSScreen
import platform.AppKit.NSView
import platform.CoreGraphics.CGDirectDisplayID
import platform.CoreVideo.CVDisplayLinkCreateWithActiveCGDisplays
import platform.CoreVideo.CVDisplayLinkRef
import platform.CoreVideo.CVDisplayLinkRefVar
import platform.CoreVideo.CVDisplayLinkRelease
import platform.CoreVideo.CVDisplayLinkSetCurrentCGDisplay
import platform.CoreVideo.CVDisplayLinkSetOutputCallback
import platform.CoreVideo.CVDisplayLinkStart
import platform.CoreVideo.CVDisplayLinkStop
import platform.CoreVideo.CVOptionFlags
import platform.CoreVideo.CVOptionFlagsVar
import platform.CoreVideo.CVReturn
import platform.CoreVideo.CVTimeStamp
import platform.CoreVideo.kCVReturnSuccess
import platform.Foundation.NSNumber
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSTimer
import platform.QuartzCore.CADisplayLink
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * The one clock a window draws on: its display's (docs/frame-clock.md).
 *
 * [request] marks the window dirty and makes sure the clock runs. On each display tick a dirty
 * window is drawn once through [draw] and the mark is cleared; a tick that finds the window
 * clean pauses the clock, so a window with nothing to draw takes no ticks. Any number of
 * requests between two ticks are one frame. A frame AppKit had drawn in between (a live resize,
 * a change of scale) is that tick's frame: [served] clears the mark.
 *
 * The clock follows the screen the window is on: on macOS 14 and later a CADisplayLink the
 * view makes, which AppKit moves between screens itself; before that a CVDisplayLink bound to
 * the window's screen and rebound by [screenChanged]; with no screen at all, a timer at 60 Hz.
 * [ticks] counts every tick the clock delivered while running and [drawn] the frames drawn on
 * them, for the tests that hold one to the other.
 */
internal class DisplayClock(
    private val view: NSView,
    private val draw: () -> Unit,
) {
    var ticks = 0L
        private set
    var drawn = 0L
        private set

    /** When the frame being drawn will be shown, in nanoseconds of system uptime. */
    var targetNanos: Long = uptimeNanos()
        private set

    /**
     * The time the frame being drawn is for: the tick's target inside a tick, and now outside
     * one (a frame AppKit asked for itself).
     */
    fun frameNanos(): Long = if (inTick) targetNanos else uptimeNanos()

    private var inTick = false
    private var dirty = false
    private var running = false
    private var closed = false
    private var source: Source? = null

    fun request() {
        if (closed) return
        dirty = true
        if (!running) start()
    }

    /** A frame reached the layer outside a tick: it is this tick's, so the tick draws nothing more. */
    fun served() {
        dirty = false
    }

    /** The window moved to another screen. */
    fun screenChanged() {
        source?.screenChanged()
    }

    fun close() {
        closed = true
        source?.close()
        source = null
        running = false
    }

    private fun start() {
        val current = source ?: makeSource().also { source = it }
        running = true
        current.resume()
    }

    private fun tick(target: Long) {
        if (closed || !running) return
        ticks++
        targetNanos = target
        if (!dirty) {
            running = false
            source?.pause()
            return
        }
        dirty = false
        drawn++
        inTick = true
        try {
            draw()
        } finally {
            inTick = false
        }
    }

    private fun makeSource(): Source = when {
        NSScreen.screens.isEmpty() -> TimerSource(::tick)
        view.respondsToSelector(NSSelectorFromString("displayLinkWithTarget:selector:")) -> ViewLinkSource(view, ::tick)
        else -> CoreVideoSource(view, ::tick)
    }

    private interface Source {
        fun resume()
        fun pause()
        fun screenChanged() {}
        fun close()
    }

    /** macOS 14 and later: the view's CADisplayLink, which follows the view's screen. */
    private class ViewLinkSource(view: NSView, tick: (Long) -> Unit) : Source {
        private val target = LinkTarget(tick)
        // AppKit declares the link it returns as a forward class (it does not import QuartzCore);
        // the object is QuartzCore's CADisplayLink.
        private val link: CADisplayLink = (view.displayLinkWithTarget(target, NSSelectorFromString("tick:")) as Any as CADisplayLink).also {
            it.addToRunLoop(NSRunLoop.mainRunLoop, NSRunLoopCommonModes)
        }

        override fun resume() {
            link.paused = false
        }

        override fun pause() {
            link.paused = true
        }

        override fun close() {
            link.invalidate()
        }
    }

    private class LinkTarget(private val tick: (Long) -> Unit) : NSObject() {
        @ObjCAction
        fun tick(link: CADisplayLink?) {
            val seconds = link?.targetTimestamp ?: return
            tick((seconds * 1_000_000_000.0).toLong())
        }
    }

    /**
     * Before macOS 14: a CVDisplayLink on the window's screen. Its callback runs on CoreVideo's
     * thread and hands the tick to the main queue, at most one at a time.
     */
    private class CoreVideoSource(private val view: NSView, tick: (Long) -> Unit) : Source {
        private val handler = CoreVideoHandler(tick)
        private val ref = StableRef.create(handler)
        private val link: CVDisplayLinkRef? = memScoped {
            val out = alloc<CVDisplayLinkRefVar>()
            if (CVDisplayLinkCreateWithActiveCGDisplays(out.ptr) == kCVReturnSuccess) out.value else null
        }

        init {
            link?.let {
                CVDisplayLinkSetOutputCallback(it, staticCFunction(::coreVideoTick), ref.asCPointer())
                screenChanged()
            }
        }

        override fun resume() {
            link?.let { CVDisplayLinkStart(it) }
        }

        override fun pause() {
            link?.let { CVDisplayLinkStop(it) }
        }

        override fun screenChanged() {
            val screen = view.window?.screen ?: return
            val number = screen.deviceDescription["NSScreenNumber"] as? NSNumber ?: return
            link?.let { CVDisplayLinkSetCurrentCGDisplay(it, number.unsignedIntValue as CGDirectDisplayID) }
        }

        override fun close() {
            link?.let {
                CVDisplayLinkStop(it)
                CVDisplayLinkRelease(it)
            }
            ref.dispose()
        }
    }

    /** No screen (a headless session): one timer at 60 Hz. */
    private class TimerSource(private val tick: (Long) -> Unit) : Source {
        private var timer: NSTimer? = null

        override fun resume() {
            if (timer != null) return
            val made = NSTimer.timerWithTimeInterval(1.0 / HEADLESS_HZ, repeats = true) { _: NSTimer? ->
                tick(uptimeNanos() + 1_000_000_000L / HEADLESS_HZ)
            }
            NSRunLoop.mainRunLoop.addTimer(made, NSRunLoopCommonModes)
            timer = made
        }

        override fun pause() {
            timer?.invalidate()
            timer = null
        }

        override fun close() = pause()
    }

    private companion object {
        const val HEADLESS_HZ = 60
    }
}

/** What CoreVideo's thread holds: the tick, and whether one is already on its way to the main queue. */
internal class CoreVideoHandler(private val tick: (Long) -> Unit) {
    private val posted = AtomicInt(0)

    fun fromCoreVideo(targetNanos: Long) {
        if (!posted.compareAndSet(0, 1)) return
        dispatch_async(dispatch_get_main_queue()) {
            posted.value = 0
            tick(targetNanos)
        }
    }
}

@Suppress("UNUSED_PARAMETER")
private fun coreVideoTick(
    link: CVDisplayLinkRef?,
    now: CPointer<CVTimeStamp>?,
    output: CPointer<CVTimeStamp>?,
    flagsIn: CVOptionFlags,
    flagsOut: CPointer<CVOptionFlagsVar>?,
    context: COpaquePointer?,
): CVReturn {
    val handler = context?.asStableRef<CoreVideoHandler>()?.get() ?: return kCVReturnSuccess
    val out = output?.pointed
    // hostTime is mach absolute time, the clock systemUptime reads; on Apple silicon one unit is
    // one nanosecond only after the timebase, so the tick's own target is taken as now plus one
    // refresh when the scale is unknown.
    val target = if (out != null && out.videoTimeScale > 0) {
        uptimeNanos() + out.videoRefreshPeriod * 1_000_000_000L / out.videoTimeScale
    } else {
        uptimeNanos()
    }
    handler.fromCoreVideo(target)
    return kCVReturnSuccess
}
