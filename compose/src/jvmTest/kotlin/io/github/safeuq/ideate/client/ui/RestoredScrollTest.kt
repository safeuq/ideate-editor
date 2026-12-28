package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class RestoredScrollTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/103
   *
   * A restored scroll starts on a whole line, never part way into one: the nearer one, at 18 px
   * lines.
   */
  @Test
  fun aRestoredScrollStartsOnAWholeLine() {
    assertEquals(27, restoredRow(row = 27, offset = 4, lineHeight = 18))
    assertEquals(28, restoredRow(row = 27, offset = 12, lineHeight = 18))
  }
}
