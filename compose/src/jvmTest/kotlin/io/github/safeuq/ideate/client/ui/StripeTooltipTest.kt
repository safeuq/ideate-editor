package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performMouseInput
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test

class StripeTooltipTest {
  private val commit =
    ToolWindow("Commit", "Commit", "expui/toolwindows/commit.svg", Place.LEFT_TOP)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/88
   *
   * The mouse over a tool window's stripe button shows a HelpTooltip with the window's name.
   */
  @Test
  fun hoveringAStripeButtonNamesTheWindow() =
    showUi(
      200,
      400,
      {
        ToolWindowBar(
          ToolWindowButtons(mapOf(Place.LEFT_TOP to listOf(commit)), emptyList()),
          open = emptySet(),
          onClick = {},
          vertical = true,
          windowFocused = true,
        )
      },
    ) {
      onAllNodesWithText("Commit").assertCountEquals(0)
      onNodeWithContentDescription("Commit").performMouseInput { moveTo(center) }
      mainClock.advanceTimeBy(2_000)
      onAllNodesWithText("Commit").assertCountEquals(1)
    }
}
