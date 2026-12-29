package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FoldRegion
import io.github.safeuq.ideate.client.session.TextEffect
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FoldedPartLookTest {
  /** Two folded parts of three blanks, one under the other, in the first two lines. */
  private fun pixelsOf(folded: TextStyle, selected: IntRange = 0..0, check: (PixelMap) -> Unit) =
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile(
              "/Main.java",
              "line\n".repeat(8),
              emptyList(),
              emptyList(),
              editable = true,
              caret = 35,
              selectionStart = selected.first,
              selectionEnd = selected.last,
              foldRegions =
                listOf(
                  FoldRegion(id = 1, start = 0, end = 4, placeholder = "   ", expanded = false),
                  FoldRegion(id = 2, start = 5, end = 9, placeholder = "   ", expanded = false),
                ),
            ),
            EditorScheme(
              "Test",
              listOf(
                mapOf(
                  "TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000),
                  "FOLDED_TEXT_ATTRIBUTES" to folded,
                ),
              ),
              listOf(
                mapOf(
                  "FOLDED_TEXT_BORDER_COLOR" to 0xFFFF00FF,
                  "SELECTION_BACKGROUND" to 0xFF0000FF,
                  "SELECTION_BACKGROUND_INACTIVE" to 0xFF0000FF,
                ),
              ),
              emptyMap(),
            ),
            EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
            Modifier.requiredSize(300.dp, 200.dp),
          )
        }
      },
    ) {
      waitForIdle()
      check(onRoot().captureToImage().toPixelMap())
    }

  private fun PixelMap.placesOf(color: Color) =
    (0 until height).flatMap { y ->
      (0 until width).filter { this[it, y] == color }.map { it to y }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1121
   *
   * A folded part is a plain rectangle as high as its line, without FOLDED_TEXT_BORDER_COLOR: two
   * under each other leave no gap and have no round corners.
   */
  @Test
  fun aFoldedPartIsAPlainRectangle() =
    pixelsOf(TextStyle(background = 0xFF00FF00)) { pixels ->
      val filled = pixels.placesOf(Color.Green)
      val columns = filled.minOf { it.first }..filled.maxOf { it.first }
      val rows = filled.minOf { it.second }..filled.maxOf { it.second }
      assertEquals(columns.count() * rows.count(), filled.size, "$columns x $rows is all filled")
      assertEquals(0, pixels.placesOf(Color.Magenta).size)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1121
   *
   * High contrast has no background for it but a boxed effect: a square frame in the line's height.
   */
  @Test
  fun aBoxedFoldedPartHasASquareFrame() =
    pixelsOf(TextStyle(effect = TextEffect.BOXED, effectColor = 0xFF00FF00)) { pixels ->
      val frame = pixels.placesOf(Color.Green)
      val left = frame.minOf { it.first }
      val rows = frame.minOf { it.second }..frame.maxOf { it.second }
      assertEquals(rows.toList(), frame.filter { it.first == left }.map { it.second }, "left side")
      assertEquals(4, frame.groupBy { it.second }.count { it.value.size > 8 }, "sides across")
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1121
   *
   * `IterationState`: the selection's color lies over the folded part's.
   */
  @Test
  fun aSelectedFoldedPartHasTheSelectionsColor() =
    pixelsOf(TextStyle(background = 0xFF00FF00), selected = 0..10) { pixels ->
      // The round corners of the selection leave some pixels of it.
      val selected = pixels.placesOf(Color.Blue).size
      assertTrue(pixels.placesOf(Color.Green).size < selected / 20)
    }
}
