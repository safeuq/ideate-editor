package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 47: Resize ▸ Stretch and Maximize keep the editor its least share. */
class StretchTest {
  private val start = PaneWeights(left = 0.2f, right = 0.3f, bottom = 0.3f)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/266
   *
   * A stretch moves the side and stops short of the edge.
   */
  @Test
  fun aStretchMovesTheSideAndStopsShortOfTheEdge() {
    assertEquals(0.25f, stretched(start, Side.LEFT, 0.05f, leftOpen = true).left, 1e-6f)
    assertEquals(0.25f, stretched(start, Side.BOTTOM, -0.05f, leftOpen = true).bottom, 1e-6f)
    assertEquals(STRETCH_LEAST, stretched(start, Side.LEFT, -1f, leftOpen = true).left)
    // The right pane's share counts from what the left pane leaves (0.8 here).
    assertEquals(
      0.8f - STRETCH_LEAST,
      stretched(start, Side.RIGHT, 1f, leftOpen = true).right,
      1e-6f,
    )
    assertEquals(
      1f - STRETCH_LEAST,
      stretched(start, Side.RIGHT, 1f, leftOpen = false).right,
      1e-6f,
    )
  }
}
