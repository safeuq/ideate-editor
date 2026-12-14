package io.github.safeuq.ideate.client.connect

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import kotlin.test.Test
import kotlin.test.assertTrue

class TakeOverDialogTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/64
   *
   * Take over is asked in a message dialog with its own title, not as a notice and two buttons on
   * the connect page.
   */
  @Test
  fun takeOverIsAskedInAMessageDialog() {
    var answered = false
    val question =
      Question("Another client uses this backend.", "Take over", title = "IDE Backend In Use") {}
    showUi(
      1000,
      700,
      {
        ConnectScreen(
          idleConnectState.copy(question = question),
          testConnectActions(answerQuestion = { answered = true }),
          testFonts,
        )
      },
    ) {
      onAllNodesWithText("IDE Backend In Use").assertCountEquals(1)
      onNodeWithText("Take over").performClick()
      waitForIdle()
      assertTrue(answered)
    }
  }
}
