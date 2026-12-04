package org.thisisthepy.compose.window.macos

import androidx.compose.ui.semantics.SemanticsConfiguration
import org.thisisthepy.compose.window.scene.SceneDeclaredElementRoles

/**
 * Where an application that declares roles of its own tells the window what a node is.
 *
 * Compose names only a few roles (a button, a checkbox, a tab). A toolkit drawn with Compose
 * often knows more: that a node is a group, a list, a tab list, a dialog, a menu. It keeps
 * that in a semantics property of its own, which this module cannot name. [of] is asked for
 * every node, before the window falls back on what it can infer, and answers an
 * [org.thisisthepy.compose.window.ElementRole] value or null for a node it has nothing to say about.
 *
 * A node with a declared role is described even when it has no label and no action: an
 * empty list is still a list, and a reader moving through the window has to be told so.
 * Without one, a labelled container reads as text, and a reader does not go inside text,
 * so whatever the container holds cannot be reached.
 *
 * It is the scene's [SceneDeclaredElementRoles], under the name this window has offered it by.
 */
public object DeclaredElementRoles {
    public var of: ((SemanticsConfiguration) -> Int?)?
        get() = SceneDeclaredElementRoles.of
        set(value) {
            SceneDeclaredElementRoles.of = value
        }
}
