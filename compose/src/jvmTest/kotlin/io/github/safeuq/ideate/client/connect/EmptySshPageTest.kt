package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.ui.theme.ClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Gateway's SSH page with no hosts (`EmptySshPage`), drawn alone at desktop size. */
@OptIn(ExperimentalTestApi::class)
class EmptySshPageTest {
  private val actions =
    SshActions(
      poll = {},
      authenticateHost = {},
      reconnect = {},
      newConnection = {},
      newProjectOn = {},
      formChanged = {},
      checkAndContinue = {},
      ideChosen = {},
      projectPathChanged = {},
      startAndConnect = {},
      authenticate = {},
      cancelDialog = {},
      dialogErrorClosed = {},
      openProject = { _, _ -> },
      removeRecent = { _, _ -> },
      stopProject = { _, _ -> },
      removeHost = {},
      listFolders = { { _, _ -> } },
      answerQuestion = {},
      cancelQuestion = {},
      cancelProgress = {},
      dismissMessage = {},
    )

  private fun emptyPage(check: androidx.compose.ui.test.ComposeUiTest.() -> Unit) =
    runDesktopComposeUiTest(width = 800, height = 600) {
      setContent {
        Column {
          SshPage(
            SshPageState(),
            actions,
            ConnectStyles(ClientFonts(FontFamily.Monospace, FontFamily.SansSerif), false),
          )
        }
      }
      waitForIdle()
      check()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/158
   *
   * With no hosts the page shows one New Project button, not New Project plus New Connection.
   */
  @Test
  fun anEmptyPageHasOneButton() = emptyPage {
    onAllNodesWithText("New Project").assertCountEquals(1)
    onAllNodesWithText("New Connection").assertCountEquals(0)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/159
   *
   * The two welcome lines are stacked with no gap between them (was 15 dp).
   */
  @Test
  fun theTwoLinesHaveNoGap() = emptyPage {
    val first = onNodeWithText("Work on your code on").getBoundsInRoot()
    val second = onNodeWithText("another host using SSH").getBoundsInRoot()
    assertEquals(first.bottom, second.top)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/163
   *
   * New Project sits 26 dp below the second line, as Gateway 2026.3 measured live.
   */
  @Test
  fun newProjectIs26DpBelowTheText() = emptyPage {
    val second = onNodeWithText("another host using SSH").getBoundsInRoot()
    val button = onNodeWithText("New Project").getBoundsInRoot()
    assertEquals(26.dp, button.top - second.bottom)
  }
}
