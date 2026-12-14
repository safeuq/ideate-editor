package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Issue 361: with every tab closed the empty editor showed the tab row's line at its top. */
class UnderTabsBorderTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/361
   *
   * With every tab closed, the empty editor has no tab row line at its top.
   */
  @Test
  fun noFileOpenNoLine() = assertFalse(underTabsBorderShown(hasTabs = false, stickyShown = false))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/80
   *
   * With tabs open, a line is drawn under the tab row.
   */
  @Test
  fun tabsShowTheLine() = assertTrue(underTabsBorderShown(hasTabs = true, stickyShown = false))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/81
   *
   * Sticky lines draw their own border, so the tab row's line is hidden while they show.
   */
  @Test
  fun stickyLinesHideIt() = assertFalse(underTabsBorderShown(hasTabs = true, stickyShown = true))
}
