package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class RestoredScrollTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/103
   *
   * A restored scroll starts on a whole line, never part way into one: 230 px above the caret at 18
   * px lines is 13 lines.
   */
  @Test
  fun aRestoredScrollStartsOnAWholeLine() {
    assertEquals(27 to 0, restoredScroll(caretRow = 40, fromTopPx = 230f, lineHeight = 18))
    assertEquals(0 to 0, restoredScroll(caretRow = 3, fromTopPx = 230f, lineHeight = 18))
  }
}
