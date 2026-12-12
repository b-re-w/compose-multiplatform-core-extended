@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.thisisthepy.compose.window.macos

import platform.AppKit.NSApplication
import kotlin.test.Test
import kotlin.test.assertFalse

/**
 * A press on the window's content never moves the window by itself.
 *
 * The content reaches under the title bar, and AppKit moves a window by a press on any view
 * there that answers true to `mouseDownCanMoveWindow`, which a view that is not opaque does
 * by default. A drag begun on a button in an application's bar then moved the window by the
 * whole distance and pressed the button too. The content starts a window drag itself, from
 * the places it means to be dragged by.
 */
class TitleAreaPressTest {
    @Test
    fun a_press_on_the_content_does_not_move_the_window() {
        NSApplication.sharedApplication()
        val window = MacosWindow(name = "title area press", width = 200, height = 120)
        try {
            assertFalse(
                window.view.mouseDownCanMoveWindow,
                "the content view lets AppKit move the window by a press on it",
            )
        } finally {
            window.window.orderOut(null)
        }
    }
}
