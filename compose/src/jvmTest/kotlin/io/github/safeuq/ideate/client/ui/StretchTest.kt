package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.ui.component.LEAST_PANE
import io.github.safeuq.ideate.client.ui.component.allowedPaneSize
import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 47: Resize ▸ Stretch and Maximize keep the editor its least size. */
class StretchTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/266
   *
   * A stretch moves the side and stops short of the edge and of the other side.
   */
  @Test
  fun aStretchMovesTheSideAndStopsShortOfTheEdge() {
    assertEquals(350f, allowedPaneSize(350f, other = 200f, room = 1000f))
    assertEquals(LEAST_PANE, allowedPaneSize(-20f, other = 200f, room = 1000f))
    assertEquals(770f, allowedPaneSize(Float.MAX_VALUE, other = 200f, room = 1000f))
    assertEquals(970f, allowedPaneSize(Float.MAX_VALUE, other = 0f, room = 1000f))
    assertEquals(LEAST_PANE, allowedPaneSize(300f, other = 200f, room = 100f))
  }
}
