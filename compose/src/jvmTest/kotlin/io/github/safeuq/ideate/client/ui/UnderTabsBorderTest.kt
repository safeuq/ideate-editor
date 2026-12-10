package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Issue 361: with every tab closed the empty editor showed the tab row's line at its top. */
class UnderTabsBorderTest {
  @Test
  fun noFileOpenNoLine() = assertFalse(underTabsBorderShown(hasTabs = false, stickyShown = false))

  @Test
  fun tabsShowTheLine() = assertTrue(underTabsBorderShown(hasTabs = true, stickyShown = false))

  @Test
  fun stickyLinesHideIt() = assertFalse(underTabsBorderShown(hasTabs = true, stickyShown = true))
}
