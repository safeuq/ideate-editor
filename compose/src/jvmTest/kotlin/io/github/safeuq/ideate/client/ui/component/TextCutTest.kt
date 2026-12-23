package io.github.safeuq.ideate.client.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals

class TextCutTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/151
   *
   * Keeps the tail of along path.
   */
  @Test
  fun keepsTheTailOfALongPath() {
    // maxLength 24: suffix (24 * 0.7) = 16, prefix 24 - 16 - 3 = 5.
    assertEquals(
      "/User...ects/XFlow/xtool",
      shortenPathWithEllipsis("/Users/safeuq/Files/Projects/XFlow/xtool", 24),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/151
   *
   * Short text unchanged.
   */
  @Test
  fun shortTextUnchanged() {
    assertEquals("~/xtool", shortenPathWithEllipsis("~/xtool", 24))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/151
   *
   * Ellipsis symbol.
   */
  @Test
  fun ellipsisSymbol() {
    // IntelliJ's own example shape: "abcdefghij" at 7 with suffix 3 → "abc…hij".
    assertEquals("abc…hij", shortenTextWithEllipsis("abcdefghij", 7, 3, useEllipsisSymbol = true))
    assertEquals("ab...ij", shortenTextWithEllipsis("abcdefghij", 7, 2))
  }

  /**
   * The Debug window's thread name was cut at the end, without its state.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/524
   */
  @Test
  fun aThreadNameIsCutInTheMiddle() {
    val name = "\"main\"@1 in group \"main\": RUNNING"
    assertEquals("\"main\"@1 i…n\": RUNNING", trimCenter(name, 22) { it.length })
    assertEquals(name, trimCenter(name, name.length) { it.length })
    assertEquals("…", trimCenter(name, 1) { it.length })
  }
}
