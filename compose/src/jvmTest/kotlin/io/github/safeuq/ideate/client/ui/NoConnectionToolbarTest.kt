package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.RunToolbarButton
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** The toolbar's red icon and label while the connection is down (`ConnectionLabelDropdown`). */
@OptIn(ExperimentalTestApi::class)
class NoConnectionToolbarTest {
  private fun toolbar(disconnected: Boolean, label: Boolean, icons: Int, labels: Int) =
    showUi(
      1000,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MainToolbar("demo", null, true, disconnected = disconnected, connectionNarrow = !label)
        }
      },
    ) {
      onAllNodesWithContentDescription("No connection").assertCountEquals(icons)
      onAllNodesWithText("No connection").assertCountEquals(labels)
      // The label itself, not the widget's button that holds it.
      if (labels > 0)
        onNodeWithText("No connection", useUnmergedTree = true).getBoundsInRoot().let {
          assertEquals(15.dp, it.bottom - it.top)
        }
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test fun nothingShowsWithAConnection() = toolbar(false, label = true, icons = 0, labels = 0)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test fun theIconAndTheLabelShowWithoutOne() = toolbar(true, label = true, icons = 1, labels = 1)

  /** Bug: https://github.com/safeuq/ideate-editor/issues/516 */
  @Test fun aPhoneUprightShowsTheIconAlone() = toolbar(true, label = false, icons = 1, labels = 0)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * A click on Run would wait for the connection and run minutes later.
   */
  @Test
  fun runIsOffWithoutAConnection() {
    val run = RunToolbarButton("Run", "Run", null, "expui/run/run.svg", enabled = true)
    for (disconnected in listOf(false, true)) showUi(
      1000,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          MainToolbar("demo", null, true, disconnected = disconnected, runButtons = listOf(run))
        }
      },
    ) {
      val button = onNodeWithContentDescription("Run")
      if (disconnected) button.assertIsNotEnabled() else button.assertIsEnabled()
    }
  }
}
