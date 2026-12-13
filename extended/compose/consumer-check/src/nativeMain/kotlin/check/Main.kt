@file:OptIn(InternalComposeUiApi::class)

package check

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import kotlin.system.exitProcess

// The program -Plink=true links: it draws through Compose's graphics into a Skia bitmap, so the
// link needs skiko's native half and Skia, and reads Icons.Default from material-icons-core.
fun main() {
    registerSkikoComposeImplementation()
    val bitmap = ImageBitmap(4, 4)
    Canvas(bitmap).drawRect(Rect(0f, 0f, 4f, 4f), Paint().apply { color = Color.Red })
    val pixels = IntArray(16)
    bitmap.readPixels(pixels)
    val ok = pixels.all { it == Color.Red.toArgb() } && addIcon.name.isNotEmpty()
    println(if (ok) "consumer-check: drew red, read ${addIcon.name}" else "consumer-check: the bitmap is not red")
    if (!ok) exitProcess(1)
}
