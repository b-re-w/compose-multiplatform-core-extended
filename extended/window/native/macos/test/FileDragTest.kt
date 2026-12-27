@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.macos

import androidx.compose.ui.geometry.Offset
import org.thisisthepy.compose.window.WindowEvent
import platform.AppKit.NSFilenamesPboardType
import platform.AppKit.NSPasteboard
import platform.AppKit.NSPasteboardTypeString
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the window's owner hears about files dragged over it, and what is read from the
 * pasteboard of a drag. AppKit's own calls into the window need a drag of another process.
 */
class FileDragTest {
    private val heard = ArrayList<WindowEvent>()
    private val files = FileDragEvents { heard += it }

    @AfterTest
    fun clear() {
        FileDrop.hovering.value = null
        FileDrop.dropped.value = emptyList()
    }

    @Test
    fun files_dropped_on_the_window_are_told_with_their_place_and_paths() {
        assertTrue(files.over(Offset(10f, 20f)))
        assertEquals(Offset(10f, 20f), FileDrop.hovering.value)
        assertTrue(files.dropped(Offset(12f, 24f), listOf("/tmp/a b.txt", "/tmp/한글.txt")))

        assertEquals(listOf(WindowEvent.FILES_ENTERED, WindowEvent.FILES_DROPPED), heard.map { it.kind })
        assertEquals(12f to 24f, heard.last().x to heard.last().y)
        assertEquals("/tmp/a b.txt\u0000/tmp/한글.txt", heard.last().text)
        assertNull(FileDrop.hovering.value)
        assertEquals(listOf("/tmp/a b.txt", "/tmp/한글.txt"), FileDrop.dropped.value)
    }

    @Test
    fun files_that_leave_are_told_once_and_not_after_a_drop() {
        files.over(Offset(1f, 1f))
        assertFalse(files.over(null))
        files.over(null)
        assertEquals(listOf(WindowEvent.FILES_ENTERED, WindowEvent.FILES_EXITED), heard.map { it.kind })

        heard.clear()
        files.over(Offset(1f, 1f))
        files.dropped(Offset(1f, 1f), listOf("/a"))
        files.over(null)
        assertEquals(listOf(WindowEvent.FILES_ENTERED, WindowEvent.FILES_DROPPED), heard.map { it.kind })
    }

    @Test
    fun files_standing_still_are_told_once_and_a_move_again() {
        files.over(Offset(1f, 1f))
        files.over(Offset(1f, 1f))
        files.over(Offset(2f, 1f))
        assertEquals(listOf(1f, 2f), heard.map { it.x })
    }

    @Test
    fun a_drop_the_scene_cannot_take_ends_as_a_leave() {
        files.over(Offset(1f, 1f))
        assertFalse(files.dropped(Offset(1f, 1f), emptyList()), "no path could be read")
        files.over(Offset(1f, 1f))
        assertFalse(files.dropped(null, listOf("/a")), "let go over a native view")
        assertEquals(
            listOf(
                WindowEvent.FILES_ENTERED, WindowEvent.FILES_EXITED,
                WindowEvent.FILES_ENTERED, WindowEvent.FILES_EXITED,
            ),
            heard.map { it.kind },
        )
    }

    @Test
    fun a_drag_that_never_carried_files_is_told_nothing() {
        assertFalse(files.over(null))
        assertFalse(files.dropped(null, emptyList()))
        assertTrue(heard.isEmpty())
    }

    @Test
    fun the_paths_are_read_from_the_pasteboard_of_a_drag() {
        val board = NSPasteboard.pasteboardWithUniqueName()
        try {
            board.declareTypes(listOf(NSFilenamesPboardType), owner = null)
            board.setPropertyList(listOf("/tmp/a b.txt", "/tmp/c.txt"), forType = NSFilenamesPboardType)
            assertTrue(FileDrop.carriesFiles(board))
            assertEquals(listOf("/tmp/a b.txt", "/tmp/c.txt"), FileDrop.paths(board))

            board.declareTypes(listOf(NSPasteboardTypeString), owner = null)
            board.setString("text", forType = NSPasteboardTypeString)
            assertFalse(FileDrop.carriesFiles(board))
            assertEquals(emptyList(), FileDrop.paths(board))
        } finally {
            board.releaseGlobally()
        }
    }
}
