/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.ui.text.platform

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SkikoComposeTestBase
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/** A text with spans is built again for every change of its paint, so a draw that changes nothing must not ask. */
class ParagraphLayouterTest : SkikoComposeTestBase() {
    private fun layouter(): ParagraphLayouter {
        val resolver = createFontFamilyResolver()
        return ParagraphLayouter(
            text = "two spans",
            textDirection = ResolvedTextDirection.Ltr,
            style = TextStyle(color = Color.Black),
            annotations = listOf(AnnotatedString.Range(SpanStyle(color = Color.Red), 0, 3)),
            placeholders = emptyList(),
            density = Density(1f),
            fontFamilyResolver = resolver,
            onFontStale = {},
            fontResolutions = ParagraphFontResolutions(resolver),
        )
    }

    @Test
    fun drawing_a_text_filled_keeps_the_paragraph_it_was_measured_with() {
        val layouter = layouter()
        val measured = layouter.layoutParagraph(100f)
        layouter.setDrawStyle(Fill)
        assertSame(measured, layouter.layoutParagraph(100f))
        layouter.setDrawStyle(null)
        assertSame(measured, layouter.layoutParagraph(100f))
    }

    @Test
    fun a_stroke_and_the_way_back_build_the_paragraph_again() {
        val layouter = layouter()
        val filled = layouter.layoutParagraph(100f)
        layouter.setDrawStyle(Stroke(2f))
        val stroked = layouter.layoutParagraph(100f)
        assertNotSame(filled, stroked)
        layouter.setDrawStyle(Fill)
        assertNotSame(stroked, layouter.layoutParagraph(100f))
    }
}
