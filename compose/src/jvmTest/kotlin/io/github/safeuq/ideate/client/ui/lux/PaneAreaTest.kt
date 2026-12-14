package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Row 168: a pane's size in backend units is rounded down, and a whole panel is drawn unscaled. */
class PaneAreaTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/197
   *
   * Odd pixel size rounds down.
   */
  @Test
  fun oddPixelSizeRoundsDown() {
    assertEquals(IntRect(10, 20, 510, 520), paneArea(20f, 40f, 1001, 1001, 2f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/197
   *
   * Even pixel size is exact.
   */
  @Test
  fun evenPixelSizeIsExact() {
    assertEquals(IntRect(10, 20, 510, 520), paneArea(20f, 40f, 1000, 1000, 2f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/197
   *
   * Fractional density rounds down.
   */
  @Test
  fun fractionalDensityRoundsDown() {
    assertEquals(IntRect(0, 0, 500, 500), paneArea(0f, 0f, 1313, 1313, 2.625f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/197
   *
   * Left and top are rounded.
   */
  @Test
  fun leftAndTopAreRounded() {
    val area = paneArea(21f, 43f, 1001, 1001, 2f)
    assertEquals(11, area.left)
    assertEquals(22, area.top)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/197
   *
   * Whole panel draws at own size.
   */
  @Test
  fun wholePanelDrawsAtOwnSize() {
    assertNull(luxDrawSize(1f, IntSize(1001, 1001)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/197
   *
   * Fitted panel draws at canvas size.
   */
  @Test
  fun fittedPanelDrawsAtCanvasSize() {
    assertEquals(IntSize(800, 600), luxDrawSize(0.8f, IntSize(800, 600)))
  }
}
