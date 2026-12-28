package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.GutterFill
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

class GutterFillTest {
  private val green = 0xFF00FF00
  private val red = 0xFFFF0000
  private val textBand = 0xFF0000FF

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/881
   *
   * A covered line has a bar 8 wide and as high as the line, and the text goes 10 to the right
   * while there is one. A mark inside a collapsed region isn't shown and takes no room; one at the
   * region's edge is, on the region's row.
   */
  @Test
  fun coveredLinesHaveBarsLeftOfTheIcons() {
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
        listOf(emptyMap()),
        emptyMap(),
      )
    fun mark(id: Long, start: Int, color: Long) =
      Highlight(id, start, start, 5999, TextStyle(), gutterFill = GutterFill(color, 8))
    // The first letters of "aa", so that the text's left edge can be seen.
    val band = Highlight(9, 0, 2, 4000, TextStyle(background = textBand))
    val plain = EditorFile("/A.java", "aa\nbb {\n cc\n dd }\nee", listOf(band), emptyList())
    var file by mutableStateOf(plain)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
          )
        }
      },
    ) {
      /** The box of all pixels in [color]: left, top, width, height; null for none. */
      fun box(color: Long): List<Int>? {
        waitForIdle()
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        val xs =
          (0 until pixels.width).filter { x ->
            (0 until pixels.height).any { pixels[x, it] == Color(color) }
          }
        val ys =
          (0 until pixels.height).filter { y ->
            (0 until pixels.width).any { pixels[it, y] == Color(color) }
          }
        return if (xs.isEmpty()) null
        else listOf(xs.first(), ys.first(), xs.last() - xs.first() + 1, ys.last() - ys.first() + 1)
      }
      val text = box(textBand)!!
      val lineHeight = text[3]

      // Lines 1 and 2 in green, line 5 in red.
      file =
        plain.copy(
          highlights = listOf(band, mark(1, 0, green), mark(2, 3, green), mark(3, 18, red)),
        )
      val (left, top, width, height) = box(green)!!
      assertEquals(listOf(8, 2 * lineHeight), listOf(width, height), "two bars that touch")
      assertEquals(text[1], top)
      assertEquals(listOf(left, top + 4 * lineHeight, 8, lineHeight), box(red))
      assertEquals(text[0] + 10, box(textBand)!![0], "the text beside the bars")

      // "{", " cc" and " dd }" in one row.
      val fold = FoldRegion(1, 6, 17, "...", expanded = false)
      file = plain.copy(foldRegions = listOf(fold), highlights = listOf(band, mark(1, 9, green)))
      assertEquals(null, box(green), "a mark inside the region")
      assertEquals(text, box(textBand))

      file = plain.copy(foldRegions = listOf(fold), highlights = listOf(band, mark(1, 17, green)))
      assertEquals(listOf(left, top + lineHeight, 8, lineHeight), box(green), "one at its edge")
    }
  }
}
