package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The Actions tab footer's text, as `StringUtil.shortenTextWithEllipsis(text, 80, 0)` gives it. */
class ActionFooterTextTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/213
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/274
   *
   * Shortens past eighty.
   */
  @Test
  fun shortensPastEighty() {
    val shortened = shortenWithEllipsis("a".repeat(81), 80)
    assertEquals("a".repeat(79) + "…", shortened)
    assertEquals(80, shortened.length)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/213
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/274
   *
   * Keeps eighty.
   */
  @Test fun keepsEighty() = assertEquals("b".repeat(80), shortenWithEllipsis("b".repeat(80), 80))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/213
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/274
   *
   * Null is empty.
   */
  @Test fun nullIsEmpty() = assertEquals("", shortenWithEllipsis(null, 80))
}
