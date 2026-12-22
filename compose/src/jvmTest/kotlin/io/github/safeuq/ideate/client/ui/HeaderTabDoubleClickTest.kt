package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A header tab's double-click (`ContentTabLabel`'s `doubleClickActions`, the terminal's Rename
 * Session) beside its select on the first click.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
@OptIn(ExperimentalTestApi::class)
class HeaderTabDoubleClickTest {
  private var selects = 0
  private var doubleClicks = 0

  private fun tab(check: androidx.compose.ui.test.ComposeUiTest.() -> Unit) =
    showUi(
      300,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          HeaderTab(
            "Remote",
            isSelected = false,
            isActive = true,
            onSelect = { selects++ },
            onClose = null,
            onDoubleClick = { doubleClicks++ },
          )
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A double-click selects the tab and runs the double-click action once.
   */
  @Test
  fun aDoubleClickRunsTheAction() = tab {
    onNodeWithText("Remote").performMouseInput { doubleClick() }
    waitForIdle()
    assertEquals(1, doubleClicks)
    assertEquals(true, selects >= 1)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * One click only selects.
   */
  @Test
  fun oneClickOnlySelects() = tab {
    onNodeWithText("Remote").performClick()
    waitForIdle()
    assertEquals(0, doubleClicks)
    assertEquals(1, selects)
  }
}
