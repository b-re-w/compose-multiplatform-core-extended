@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.macos

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import org.thisisthepy.compose.window.WindowEvent
import platform.AppKit.NSPasteboard
import platform.AppKit.NSPasteboardTypeFileURL
import platform.AppKit.NSPasteboardURLReadingFileURLsOnlyKey
import platform.Foundation.NSURL

/**
 * Files let go over the window, and where.
 *
 * Compose's own drag and drop does not reach this platform: the event type it hands a
 * target is declared and never filled in, and a target attached through it is never
 * called. So the window takes the drop itself and the screen is told through the same
 * Host event the other platforms send, which is what keeps an application's code the same
 * everywhere.
 *
 * What is carried is paths. A drag of anything else is refused at the edge of the window,
 * so the reader sees the no-entry cursor rather than a drop that quietly does nothing.
 */
object FileDrop {

    /** Where the pointer is while something is being dragged over the window. */
    val hovering = mutableStateOf<Offset?>(null)

    /** The paths of the last drop, in the order the platform listed them. */
    val dropped = mutableStateOf<List<String>>(emptyList())

    /** True where what is being dragged is files rather than text or anything else. */
    fun carriesFiles(pasteboard: NSPasteboard): Boolean =
        pasteboard.types?.contains(NSPasteboardTypeFileURL) == true

    /**
     * Reads the paths out of a drag.
     *
     * They are read as file URLs, one for each item, which is how AppKit has files carried since
     * it deprecated the single list of names (`NSFilenamesPboardType`). A URL that has no path is
     * dropped and the rest are kept: one unreadable name must not lose the other nine.
     */
    fun paths(pasteboard: NSPasteboard): List<String> =
        pasteboard.readObjectsForClasses(
            listOf(NSURL.`class`()),
            options = mapOf(NSPasteboardURLReadingFileURLsOnlyKey to true),
        ).orEmpty().mapNotNull { (it as? NSURL)?.path }.filter { it.isNotEmpty() }
}

/**
 * Tells the window's owner about files dragged over it, as [WindowEvent.FILES_ENTERED],
 * [WindowEvent.FILES_DROPPED] and [WindowEvent.FILES_EXITED], the events the other platforms'
 * windows send, and keeps [FileDrop] alongside.
 *
 * Every entry ends in one drop or one exit. AppKit repeats itself while the files stand still
 * over the window, and those repeats are not sent.
 */
internal class FileDragEvents(private val report: (WindowEvent) -> Unit) {
    private var last: Offset? = null

    /** The files are at [at] in the scene, or no longer over it when null. Whether it takes them. */
    fun over(at: Offset?): Boolean {
        if (at == last) return at != null
        last = at
        FileDrop.hovering.value = at
        if (at == null) send(WindowEvent.FILES_EXITED, Offset.Zero) else send(WindowEvent.FILES_ENTERED, at)
        return at != null
    }

    /** The files were let go at [at]. Whether the scene took them. */
    fun dropped(at: Offset?, paths: List<String>): Boolean {
        if (at == null || paths.isEmpty()) {
            over(null)
            return false
        }
        last = null
        FileDrop.hovering.value = null
        FileDrop.dropped.value = paths
        // NUL is the one byte no path may contain.
        send(WindowEvent.FILES_DROPPED, at, paths.joinToString("\u0000"))
        return true
    }

    private fun send(kind: Int, at: Offset, text: String = "") = report(
        WindowEvent(
            kind = kind,
            x = at.x, y = at.y, buttons = 0, modifiers = 0, keyCode = 0, codePoint = 0,
            text = text,
        ),
    )
}
