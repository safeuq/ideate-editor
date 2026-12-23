package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A header's tabs as one drop-down (`ComboContentLayout`).
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/482
 */
@OptIn(ExperimentalTestApi::class)
class GroupedHeaderTabsTest {
  private val selected = mutableListOf<Int>()

  private fun header(names: List<String>, grouped: Boolean, check: ComposeUiTest.() -> Unit) =
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          HeaderTabs(HeaderTabList(names, 0) { selected += it }, isActive = true, grouped)
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/482
   *
   * Grouped, only the selected tab's name shows; a click on it lists all, and a row selects.
   */
  @Test
  fun groupedTabsAreChosenFromAList() =
    header(listOf("Main", "Slow"), grouped = true) {
      onAllNodesWithText("Slow").assertCountEquals(0)
      onNodeWithText("Main").performClick()
      waitForIdle()
      onNodeWithText("Slow").performClick()
      waitForIdle()
      assertEquals(listOf(1), selected)
      onAllNodesWithText("Slow").assertCountEquals(0)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/482
   *
   * One grouped tab is only its name (`isToDrawCombo`); ungrouped, each tab shows.
   */
  @Test
  fun oneTabHasNoList() {
    header(listOf("Main"), grouped = true) {
      onNodeWithText("Main").performClick()
      waitForIdle()
      onAllNodesWithText("Main").assertCountEquals(1)
    }
    header(listOf("Main", "Slow"), grouped = false) {
      onNodeWithText("Main").assertExists()
      onNodeWithText("Slow").assertExists()
    }
  }
}
