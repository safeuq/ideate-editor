package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

class TabCloseTest {
  private val tabs = listOf("A.java", "B.java", "C.java")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/379
   *
   * Selects the left neighbour.
   */
  @Test
  fun selectsTheLeftNeighbour() {
    assertEquals("B.java", tabToSelectAfterClose(tabs, closedIndex = 2))
    assertEquals("A.java", tabToSelectAfterClose(tabs, closedIndex = 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/379
   *
   * First tab selects the next one.
   */
  @Test
  fun firstTabSelectsTheNextOne() {
    assertEquals("B.java", tabToSelectAfterClose(tabs, closedIndex = 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/379
   *
   * Last remaining tab selects nothing.
   */
  @Test
  fun lastRemainingTabSelectsNothing() {
    assertEquals(null, tabToSelectAfterClose(listOf("A.java"), closedIndex = 0))
  }
}
