@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.macos

import androidx.compose.ui.geometry.Offset
import org.thisisthepy.compose.window.WindowEvent
import platform.AppKit.NSFilenamesPboardType
import platform.AppKit.NSPasteboard
import platform.Foundation.NSURL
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
    fun the_paths_are_read_from_a_drag_of_file_urls() = onABoard { board ->
        // One item for each file, which is how AppKit asks a source to write them.
        val paths = listOf("/tmp/a b.txt", "/tmp/c#1 100%.txt")
        board.clearContents()
        assertTrue(board.writeObjects(paths.map { NSURL.fileURLWithPath(it) }), "the URLs were not written")
        assertTrue(FileDrop.carriesFiles(board), "types: ${board.types}")
        assertEquals(paths, FileDrop.paths(board), "types: ${board.types}")
    }

    @Test
    fun the_paths_are_read_from_a_drag_of_the_older_list_of_names() = onABoard { board ->
        val paths = listOf("/tmp/a b.txt", "/tmp/c.txt")
        board.declareTypes(listOf(NSFilenamesPboardType), owner = null)
        assertTrue(board.setPropertyList(paths, forType = NSFilenamesPboardType), "the list was not written")
        assertTrue(FileDrop.carriesFiles(board), "types: ${board.types}")
        assertEquals(paths, FileDrop.paths(board), "types: ${board.types}")
    }

    @Test
    fun a_drag_of_text_or_of_a_web_address_carries_no_files() = onABoard { board ->
        board.clearContents()
        assertTrue(board.writeObjects(listOf("text")))
        assertFalse(FileDrop.carriesFiles(board), "types: ${board.types}")
        assertEquals(emptyList(), FileDrop.paths(board))

        board.clearContents()
        assertTrue(board.writeObjects(listOf(NSURL(string = "https://example.com/a.txt"))))
        assertFalse(FileDrop.carriesFiles(board), "types: ${board.types}")
        assertEquals(emptyList(), FileDrop.paths(board))
    }

    private fun onABoard(check: (NSPasteboard) -> Unit) {
        val board = NSPasteboard.pasteboardWithUniqueName()
        try {
            check(board)
        } finally {
            board.releaseGlobally()
        }
    }
}
