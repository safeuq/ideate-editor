package io.github.safeuq.ideate.client.connect

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import kotlin.test.Test
import kotlin.test.assertEquals

class HostKeyQuestionTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/24
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/18
   *
   * The host key question has Gateway's title, "Connecting To Remote Host" (it was "SSH").
   */
  @Test
  fun theHostKeyQuestionHasGatewaysTitle() =
    showUi(
      800,
      600,
      {
        SshOverlays(
          SshPageState(
            question = Question("The authenticity of host 'mac' cannot be established.", "OK") {},
          ),
          testSshActions,
          testFonts,
        )
      },
    ) {
      onAllNodesWithText("Connecting To Remote Host").assertCountEquals(1)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/4
   *
   * The question is a message dialog above the waiting Connect to SSH dialog, so its OK can be
   * clicked (it was in the page, under the modal dialog, out of reach).
   */
  @Test
  fun theQuestionIsAnsweredAboveTheConnectDialog() {
    var answers = 0
    showUi(
      800,
      600,
      {
        SshOverlays(
          SshPageState(
            dialog = SshDialog.NewConnection(SshForm(user = "me", host = "mac"), null),
            question = Question("The authenticity of host 'mac' cannot be established.", "OK") {},
          ),
          sshActions(answerQuestion = { answers++ }),
          testFonts,
        )
      },
    ) {
      onNodeWithText("OK").performClick()
      waitForIdle()
      assertEquals(1, answers)
    }
  }
}
