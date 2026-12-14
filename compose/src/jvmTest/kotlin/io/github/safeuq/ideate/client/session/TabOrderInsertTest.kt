package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tab order: a new editor goes right after the selected tab, matching the client's
 * `EditorWindow.addComposite` default of `tabbedPane.selectedIndex + 1`.
 */
class TabOrderInsertTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/356
   *
   * D after selected b.
   */
  @Test
  fun dAfterSelectedB() {
    // A, B, C + D opens with B selected → A, B, D, C (D goes after B at index 1+1=2)
    assertEquals(2, indexForNewTab(listOf("A", "B", "C"), "B"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/356
   *
   * D after selected a.
   */
  @Test
  fun dAfterSelectedA() {
    // Brief's example: A, B, C with A selected, D opens → A, D, B, C
    assertEquals(1, indexForNewTab(listOf("A", "B", "C"), "A"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/356
   *
   * D at end when no selection.
   */
  @Test
  fun dAtEndWhenNoSelection() {
    // A, B, C + D opens with no selection → A, B, C, D
    assertEquals(3, indexForNewTab(listOf("A", "B", "C"), null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/356
   *
   * D at end when selected not in order.
   */
  @Test
  fun dAtEndWhenSelectedNotInOrder() {
    // A, B, C + D opens with X selected (not in order) → A, B, C, D
    assertEquals(3, indexForNewTab(listOf("A", "B", "C"), "X"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/356
   *
   * D after selected c.
   */
  @Test
  fun dAfterSelectedC() {
    // A, B, C + D opens with C selected → A, B, C, D
    assertEquals(3, indexForNewTab(listOf("A", "B", "C"), "C"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/356
   *
   * Empty order with selected.
   */
  @Test
  fun emptyOrderWithSelected() {
    // No tabs yet, D opens with A selected (not in order) → D
    assertEquals(0, indexForNewTab(emptyList(), "A"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/356
   *
   * Empty order no selected.
   */
  @Test
  fun emptyOrderNoSelected() {
    // No tabs, no selection, D opens → D
    assertEquals(0, indexForNewTab(emptyList(), null))
  }
}
