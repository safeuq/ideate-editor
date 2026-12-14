package io.github.safeuq.ideate.client.connect

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import kotlin.test.Test

class ProgressPopupTextTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/149
   *
   * A progress popup names no project: "Connecting to IDE Backend", not "Connecting to alpha".
   */
  @Test
  fun theConnectingPopupNamesNoProject() =
    showUi(
      1000,
      700,
      {
        ConnectScreen(
          idleConnectState.copy(
            opening = OpeningProgress("/work/alpha", "Checking for a running IDE Backend", true),
          ),
          testConnectActions(),
          testFonts,
        )
      },
    ) {
      onAllNodesWithText("Connecting to IDE Backend").assertCountEquals(1)
      onAllNodesWithText("alpha", substring = true).assertCountEquals(0)
    }
}
