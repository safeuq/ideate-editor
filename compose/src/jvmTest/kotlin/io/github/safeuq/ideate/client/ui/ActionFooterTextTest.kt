package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The Actions tab footer's text, as `StringUtil.shortenTextWithEllipsis(text, 80, 0)` gives it. */
class ActionFooterTextTest {
  @Test
  fun shortensPastEighty() {
    val shortened = shortenWithEllipsis("a".repeat(81), 80)
    assertEquals("a".repeat(79) + "…", shortened)
    assertEquals(80, shortened.length)
  }

  @Test fun keepsEighty() = assertEquals("b".repeat(80), shortenWithEllipsis("b".repeat(80), 80))

  @Test fun nullIsEmpty() = assertEquals("", shortenWithEllipsis(null, 80))
}
