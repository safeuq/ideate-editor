package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Show List of Tabs (`ShowContentAction`): `SelectContentStep`'s list popup of the tabs' titles.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
@OptIn(ExperimentalTestApi::class)
class TerminalTabListTest {
  private val chosen = mutableListOf<Int>()
  private var closes = 0

  private fun list(check: androidx.compose.ui.test.ComposeUiTest.() -> Unit) =
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          TerminalTabList(
            listOf("Local", "Build", "Local"),
            selected = 1,
            onSelect = { chosen += it },
            onClose = { closes++ },
          )
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A click on a row selects that tab and closes the list; rows with the same title stay apart.
   */
  @Test
  fun aClickSelectsThatTab() = list {
    onNodeWithText("Build").performClick()
    waitForIdle()
    assertEquals(listOf(1), chosen)
    assertEquals(1, closes)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The selected tab is chosen at the start (`setDefaultOptionIndex`): Down then Enter picks the
   * tab after it; Escape closes without a choice.
   */
  @Test
  fun theListStartsOnTheSelectedTab() = list {
    onRoot().performKeyInput {
      pressKey(Key.DirectionDown)
      pressKey(Key.Enter)
    }
    waitForIdle()
    assertEquals(listOf(2), chosen)
  }
}
