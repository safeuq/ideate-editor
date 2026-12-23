package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsRecheckTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/575
   *
   * A choice in a page's list closes the list: the page is checked again, so Apply gets enabled.
   */
  @Test
  fun aClosedListRechecksThePage() {
    var shown by mutableStateOf(listOf(7))
    var checks = 0
    showUi(100, 100, content = { RecheckAfterPopups(shown) { checks++ } }) {
      waitForIdle()
      val before = checks
      shown = emptyList()
      waitForIdle()
      assertEquals(before + 1, checks)
    }
  }
}
