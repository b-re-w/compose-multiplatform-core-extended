package org.thisisthepy.compose.window.macos

import androidx.compose.ui.semantics.SemanticsConfiguration
import org.thisisthepy.compose.window.ElementRole
import org.thisisthepy.compose.window.scene.SceneDeclaredElementRoles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * A role the application declares to the macOS window reaches the scene that describes the
 * window to a reader: [DeclaredElementRoles] is the scene's hook under the window's name. What
 * the scene does with a declared role is held by the scene's SceneAccessibilityTest.
 */
class DeclaredElementRolesTest {

    @Test
    fun a_hook_declared_to_the_window_is_the_one_the_scene_asks() {
        val previous = DeclaredElementRoles.of
        try {
            val hook: (SemanticsConfiguration) -> Int? = { ElementRole.GROUP }
            DeclaredElementRoles.of = hook
            assertSame(hook, SceneDeclaredElementRoles.of)
            assertEquals(ElementRole.GROUP, SceneDeclaredElementRoles.of?.invoke(SemanticsConfiguration()))
            DeclaredElementRoles.of = null
            assertEquals(null, SceneDeclaredElementRoles.of)
        } finally {
            DeclaredElementRoles.of = previous
        }
    }
}
