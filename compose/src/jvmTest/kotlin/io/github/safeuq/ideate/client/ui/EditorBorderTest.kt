package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class EditorBorderTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/80
   *
   * The phone footer's line ([EditorBorder]) is a 1 dp stroke as the gutter's line is, not a 1 dp
   * box. At the S24+'s density, 2.625, a box is rounded to 3 solid pixel rows; the stroke covers 2
   * rows and part of the third.
   */
  @Test
  fun aOneDpLineIsAStrokeNotARoundedBox() =
    showUi(
      40,
      20,
      content = {
        CompositionLocalProvider(LocalDensity provides Density(2.625f)) {
          Column(Modifier.fillMaxSize().background(Color.Black)) {
            EditorBorder(Color.White)
            Box(Modifier.fillMaxSize())
          }
        }
      },
    ) {
      val pixels = onRoot().captureToImage().toPixelMap()
      val rows = (0..3).map { y -> (pixels[10, y].red * 255).toInt() }
      assertEquals(255, rows[0], "row 0 of $rows")
      assertEquals(255, rows[1], "row 1 of $rows")
      assert(rows[2] in 1..254) { "row 2 should be partly covered: $rows" }
      assertEquals(0, rows[3], "row 3 of $rows")
    }
}
