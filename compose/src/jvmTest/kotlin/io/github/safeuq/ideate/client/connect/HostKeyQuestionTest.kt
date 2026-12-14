package io.github.safeuq.ideate.client.connect

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import kotlin.test.Test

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
}
