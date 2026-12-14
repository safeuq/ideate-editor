package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Swing's `FontMetrics` rounding for Inter; 13 → 13 + 4 is what the client's JBR measured (row
 * 171).
 */
class UiLineBoxTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/194
   *
   * Inter ascent and descent round up on their own.
   */
  @Test
  fun interAscentAndDescentRoundUpOnTheirOwn() {
    assertEquals(UiLineBox(11, 3), UiLineBox.of(11f))
    assertEquals(UiLineBox(12, 3), UiLineBox.of(12f))
    assertEquals(UiLineBox(13, 4), UiLineBox.of(13f))
    assertEquals(UiLineBox(14, 4), UiLineBox.of(14f))
    assertEquals(UiLineBox(16, 4), UiLineBox.of(16f))
    assertEquals(17, UiLineBox.of(13f).height)
  }
}
