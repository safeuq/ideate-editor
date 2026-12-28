package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The mouse wheel over a row of tabs. */
@OptIn(ExperimentalTestApi::class)
class WheelScrollsSidewaysTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1002
   *
   * With more tabs than fit, an upright turn scrolls the row, and back; a sideways one still does.
   */
  @Test
  fun anUprightTurnScrollsTheRow() {
    val scroll = ScrollState(0)
    showUi(
      200,
      40,
      {
        Row(
          Modifier.fillMaxSize()
            .testTag("row")
            .wheelScrollsSideways(scroll)
            .horizontalScroll(scroll),
        ) {
          Box(Modifier.size(1000.dp, 40.dp))
        }
      },
    ) {
      onNodeWithTag("row").performMouseInput {
        moveTo(center)
        scroll(3f)
      }
      waitForIdle()
      assertTrue(scroll.value > 0, "down: ${scroll.value}")
      onNodeWithTag("row").performMouseInput { scroll(-3f) }
      waitForIdle()
      assertEquals(0, scroll.value)
      onNodeWithTag("row").performMouseInput { scroll(3f, ScrollWheel.Horizontal) }
      waitForIdle()
      assertTrue(scroll.value > 0, "sideways: ${scroll.value}")
    }
  }
}
