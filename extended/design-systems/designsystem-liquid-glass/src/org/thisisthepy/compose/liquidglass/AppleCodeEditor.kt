package org.thisisthepy.compose.liquidglass

import androidx.compose.ui.unit.dp
import org.thisisthepy.compose.designsystem.CodeEditorStyle
import org.thisisthepy.compose.designsystem.ColorRole
import org.thisisthepy.compose.designsystem.DesignTheme
import org.thisisthepy.compose.designsystem.UnderlineShape
import org.thisisthepy.compose.designsystem.defaultCodeEditorStyle

/**
 * Xcode's editor: the numbers in the secondary label colour on the page itself with no
 * rule beside them, the current line a faint wash of the accent, a straight line under
 * a problem rather than a squiggle, and a suggestion in grey.
 *
 * Here because Apple's two languages share it: an editor is content, and the material is for
 * what floats over content.
 */
fun appleCodeEditorStyle(theme: DesignTheme): CodeEditorStyle =
    defaultCodeEditorStyle(theme).copy(
        container = theme.color(ColorRole.Background),
        gutter = theme.color(ColorRole.Background),
        currentLine = theme.color(ColorRole.Primary).copy(alpha = 0.08f),
        underline = UnderlineShape.Straight,
        hintUnderline = UnderlineShape.Dotted,
        underlineWidth = 1.5.dp,
        ghostTextAlpha = 0.45f,
        textInset = 10.dp,
    )
