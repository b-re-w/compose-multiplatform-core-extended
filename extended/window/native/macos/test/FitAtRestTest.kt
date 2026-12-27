@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
)

package org.thisisthepy.compose.window.macos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.Foundation.NSDate
import platform.Foundation.NSDefaultRunLoopMode
import platform.Foundation.NSMakeRect
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.Foundation.NSTimer
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runMode
import kotlin.concurrent.AtomicInt
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A window at rest fits its drawable to its size, and nobody sees it happen.
 *
 * The layer's surfaces are replaced by smaller ones while the window stands on the screen. A
 * blank or a stale one shown in between, or a frame a pixel out of place, would be a flicker in
 * a window nobody is touching. So the window's own image is taken over and over, on a thread of
 * its own so that no moment of the main one is left out, from before the fit until well after
 * it, and every image must be the same as the first.
 */
class FitAtRestTest {
    /** An image of a window, in backing pixels. */
    private class Picture(val width: Int, val height: Int, val pixels: ByteArray)

    /** Images of [number]'s window compared with [reference] until told to stop, on a worker. */
    private class Watch(val number: UInt, val reference: Picture, val skipTop: Int, val skipEnd: Int) {
        val stop = AtomicInt(0)
        val taken = AtomicInt(0)
        val missing = AtomicInt(0)
        val different = AtomicInt(0)
    }

    private companion object {
        const val WIDTH = 520
        const val HEIGHT = 360

        // The strip with the title and the buttons, which change with the active application.
        const val TITLE = 60

        // The rounded corners and the line the system draws along a window's edge, which are
        // somewhere else once the window grows.
        const val CORNER = 40
        const val CELL = 6f

        /** The window's own image, which a process may take of its own windows without permission. */
        fun picture(number: UInt): Picture? = autoreleasepool {
            // kCGWindowListOptionIncludingWindow; kCGWindowImageBoundsIgnoreFraming and
            // kCGWindowImageBestResolution, so one pixel of the image is one backing pixel.
            @Suppress("DEPRECATION")
            val image = platform.CoreGraphics.CGWindowListCreateImage(
                platform.CoreGraphics.CGRectNull.readValue(), 1u shl 3, number, (1u shl 0) or (1u shl 3),
            ) ?: return@autoreleasepool null
            val width = platform.CoreGraphics.CGImageGetWidth(image).toInt()
            val height = platform.CoreGraphics.CGImageGetHeight(image).toInt()
            if (width <= 0 || height <= 0) {
                platform.CoreGraphics.CGImageRelease(image)
                return@autoreleasepool null
            }
            val pixels = ByteArray(width * height * 4)
            pixels.usePinned { pinned ->
                val space = platform.CoreGraphics.CGColorSpaceCreateDeviceRGB()
                val context = platform.CoreGraphics.CGBitmapContextCreate(
                    pinned.addressOf(0), width.toULong(), height.toULong(), 8u, (width * 4).toULong(), space,
                    platform.CoreGraphics.CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value,
                )
                platform.CoreGraphics.CGContextDrawImage(
                    context, platform.CoreGraphics.CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image,
                )
                platform.CoreGraphics.CGContextRelease(context)
                platform.CoreGraphics.CGColorSpaceRelease(space)
            }
            platform.CoreGraphics.CGImageRelease(image)
            Picture(width, height, pixels)
        }

        /**
         * Whether [a] and [b] show the same thing in the part both have, leaving out [skipTop]
         * rows at the top, and [skipEnd] rows at the bottom and columns at the right of the smaller one. [shift] looks at [b]
         * that many pixels lower, to show that a picture out of place is told apart.
         */
        fun same(a: Picture, b: Picture, skipTop: Int, skipEnd: Int, shift: Int = 0): Boolean {
            val width = minOf(a.width, b.width) - skipEnd
            val rows = minOf(a.height, b.height) - skipEnd - shift
            for (y in skipTop until rows) {
                val rowA = y * a.width * 4
                val rowB = (y + shift) * b.width * 4
                for (x in 0 until width * 4) if (a.pixels[rowA + x] != b.pixels[rowB + x]) return false
            }
            return true
        }
    }

    private fun turnUntil(seconds: Double, done: () -> Boolean = { false }): Boolean {
        val begun = kotlin.time.TimeSource.Monotonic.markNow()
        while (begun.elapsedNow().inWholeMilliseconds < seconds * 1000) {
            if (done()) return true
            NSRunLoop.currentRunLoop.runMode(NSDefaultRunLoopMode, beforeDate = NSDate.dateWithTimeIntervalSinceNow(0.005))
        }
        return done()
    }

    private fun drawableOf(window: MacosWindow): Pair<Int, Int> =
        window.metalSurface.layer.drawableSize.useContents { width.toInt() to height.toInt() }

    /** Watches the window until its drawable fits it and for a second more; every image must be [reference]. */
    private fun fitsUnseen(window: MacosWindow, reference: Picture, what: String) {
        val metal = window.metalSurface
        val size = metal.widthInPixels to metal.heightInPixels
        assertTrue(drawableOf(window) != size, "$what: the drawable is rounded up before the window rests")
        val scale = window.window.backingScaleFactor
        val watch = Watch(window.window.windowNumber.toUInt(), reference, (TITLE * scale).toInt(), 0)
        val worker = Worker.start(name = "fit at rest")
        val watching = worker.execute(TransferMode.SAFE, { watch }) { on ->
            while (on.stop.value == 0) {
                val now = picture(on.number)
                when {
                    now == null -> on.missing.incrementAndGet()
                    now.width != on.reference.width || now.height != on.reference.height ||
                        !same(on.reference, now, on.skipTop, on.skipEnd) -> on.different.incrementAndGet()
                }
                on.taken.incrementAndGet()
            }
        }
        var before = 0
        var after = 0
        try {
            assertTrue(turnUntil(5.0) { watch.taken.value >= 5 }, "$what: the window's image is taken")
            assertTrue(turnUntil(10.0) { drawableOf(window) == size }, "$what: the drawable never fitted the window")
            before = watch.taken.value
            turnUntil(1.0)
            after = watch.taken.value
        } finally {
            watch.stop.value = 1
            watching.result
            worker.requestTermination().result
        }
        assertTrue(before >= 5 && after - before >= 5, "$what: $before images before the fit, ${after - before} after it")
        assertEquals(0, watch.missing.value, "$what: images that could not be taken")
        assertEquals(0, watch.different.value, "$what: of ${watch.taken.value} images, those unlike the one before the fit")
    }

    @Test
    fun nfr17_a_window_at_rest_fits_its_drawable_and_no_image_of_it_changes() {
        val window = MacosWindow(name = "fit at rest", width = WIDTH, height = HEIGHT)
        // Long enough to look at the window first, and shorter than the five seconds it ships with.
        window.idlePurge = IdleGpuPurge(idleNanos = 3_000_000_000L)
        var frames = 0
        window.onFrameDrawn = { _, _ -> frames++ }
        val timer = NSTimer.timerWithTimeInterval(1.0 / 60.0, repeats = true) { _: NSTimer? -> window.pumpHost(0L) }
        try {
            window.setContent {
                // Small cells of many colours, so a picture one pixel out of place is another picture.
                Canvas(Modifier.fillMaxSize()) {
                    for (row in 0 until (size.height / CELL).toInt() + 1) {
                        for (column in 0 until (size.width / CELL).toInt() + 1) {
                            val mixed = (row * 7919 + column * 104729) xor (row * column * 31)
                            drawRect(
                                Color(0xFF000000L or (mixed.toLong() * 2654435761L and 0xFFFFFFL)),
                                Offset(column * CELL, row * CELL),
                                Size(CELL, CELL),
                            )
                        }
                    }
                }
            }
            NSRunLoop.mainRunLoop.addTimer(timer, forMode = NSRunLoopCommonModes)
            turnUntil(1.0)
            assertTrue(frames > 0, "the window drew")
            val number = window.window.windowNumber.toUInt()
            val scale = window.window.backingScaleFactor
            val top = (TITLE * scale).toInt()
            val corner = (CORNER * scale).toInt()
            val opened = assertNotNull(picture(number), "no image of the window can be taken here")
            assertFalse(same(opened, opened, top, corner, shift = 1), "a picture one pixel lower is told apart")
            fitsUnseen(window, opened, "opened")

            // Fitted, it is left alone: nothing more is drawn, and the cache is given back.
            assertTrue(turnUntil(8.0) { window.metalSurface.gpuPurges >= 1 }, "the cache is emptied once fitted")
            val framesAtRest = frames
            val purges = window.metalSurface.gpuPurges
            turnUntil(4.0)
            assertEquals(framesAtRest, frames, "a fitted window at rest draws nothing")
            assertEquals(purges, window.metalSurface.gpuPurges, "and empties its cache once")

            // The first new size takes a rounded drawable again, and the picture follows at once.
            val left = window.window.frame.useContents { origin.x }
            val end = window.window.frame.useContents { origin.y + size.height }
            val wide = window.window.frame.useContents { size.width }
            val high = window.window.frame.useContents { size.height }
            window.window.setFrame(NSMakeRect(left, end - high - 60.0, wide + 40.0, high + 60.0), display = true)
            assertEquals(
                MetalSurface.roundUp(window.metalSurface.widthInPixels) to
                    MetalSurface.roundUp(window.metalSurface.heightInPixels),
                drawableOf(window),
                "a new size rounds the drawable up again",
            )
            turnUntil(0.5)
            val grown = assertNotNull(picture(number), "no image of the grown window can be taken")
            assertTrue(grown.width > opened.width && grown.height > opened.height, "the window grew")
            assertTrue(same(opened, grown, top, corner), "what the window showed stays where it was as it grows")
            fitsUnseen(window, grown, "grown")
        } finally {
            timer.invalidate()
            // Taken off the screen rather than closed, as the other window tests do.
            window.window.orderOut(null)
        }
    }
}
