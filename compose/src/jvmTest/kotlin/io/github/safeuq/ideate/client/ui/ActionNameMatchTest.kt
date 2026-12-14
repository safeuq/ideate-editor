package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** The Actions tab's match highlight, as `SeActionItemPresentationRenderer.speedSearchRange`. */
class ActionNameMatchTest {
  private fun highlighted(name: String, pattern: String, selected: Boolean = true) =
    actionNameMatch(name, pattern, selected).spanStyles.map { it.start until it.end }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/274
   *
   * The selected row highlights the first place the whole query appears, ignoring case.
   */
  @Test
  fun `the selected row highlights the first place the whole query appears, ignoring case`() {
    assertEquals(listOf(9 until 13), highlighted("Reformat Code", "code"))
    assertEquals(listOf(0 until 10), highlighted("Reset Font Size in All Editors", "reset font"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/274
   *
   * Other rows and queries that matched by words or initials highlight nothing.
   */
  @Test
  fun `other rows and queries that matched by words or initials highlight nothing`() {
    assertEquals(emptyList(), highlighted("Reformat Code", "code", selected = false))
    assertEquals(emptyList(), highlighted("Reformat Code", "refo co"))
    assertEquals(emptyList(), highlighted("Reformat Code", ""))
  }
}
