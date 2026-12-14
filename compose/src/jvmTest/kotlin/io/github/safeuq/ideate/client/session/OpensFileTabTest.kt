package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.TextControlLocation
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpensFileTabTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/208
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/277
   *
   * Only an EditorTab control makes a file tab.
   */
  @Test
  fun `only an EditorTab control makes a file tab`() {
    assertTrue(opensFileTab(listOf(TextControlLocation.EditorTab)))
    assertTrue(opensFileTab(listOf(TextControlLocation.EditorTab, TextControlLocation.Diff)))
    assertFalse(opensFileTab(emptyList()))
    assertFalse(opensFileTab(listOf(TextControlLocation.Diff)))
  }
}
