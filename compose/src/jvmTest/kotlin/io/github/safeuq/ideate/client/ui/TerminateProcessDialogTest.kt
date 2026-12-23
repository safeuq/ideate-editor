package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.terminal.TerminateQuestion
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.terminal.HideWithLastTab
import io.github.safeuq.ideate.client.ui.terminal.TerminalWindowShown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Closing terminals: the question about running processes, and the window that hides with its last
 * tab.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminateProcessDialogTest {
  private fun question(vararg titles: String) =
    TerminateQuestion(titles.toList(), emptyList(), emptyList())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * One process is named in the title and the text (`TerminateRemoteProcessDialog`), and the "Don't
   * ask again" box goes with the answer.
   */
  @Test
  fun oneProcessIsNamed() {
    val answers = mutableListOf<Pair<Boolean, Boolean>>()
    showUi(
      800,
      400,
      {
        TerminateProcessDialog(question("vim a")) { terminate, doNotAsk ->
          answers += terminate to doNotAsk
        }
      },
    ) {
      onNodeWithText("Process 'vim a' Is Running").assertExists()
      onNodeWithText("Do you want to terminate the process 'vim a'?").assertExists()
      onNodeWithText("Cancel").performClick()
      onNodeWithText("Don't ask again").performClick()
      onNodeWithText("Terminate").performClick()
      waitForIdle()
      assertEquals(listOf(false to false, true to true), answers)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Several processes share one question.
   */
  @Test
  fun severalProcessesAreListed() {
    showUi(800, 400, { TerminateProcessDialog(question("vim a", "Build")) { _, _ -> } }) {
      onNodeWithText("Processes Are Running").assertExists()
      onNodeWithText("Do you want to terminate the processes: 'vim a', 'Build'?").assertExists()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * `exit` in the last tab hides the window; before, only its close buttons did, and an empty
   * window stayed. A window still waiting for its first tab stays, and so does one whose project
   * closes.
   */
  @Test
  fun theWindowHidesWithItsLastTab() {
    var hidden = 0
    var hasTabs by mutableStateOf(false)
    var ready by mutableStateOf(true)
    showUi(100, 100, { HideWithLastTab(hasTabs, ready) { hidden++ } }) {
      waitForIdle()
      assertEquals(0, hidden)
      hasTabs = true
      waitForIdle()
      hasTabs = false
      waitForIdle()
      assertEquals(1, hidden)
      hasTabs = true
      waitForIdle()
      ready = false
      hasTabs = false
      waitForIdle()
      assertEquals(1, hidden)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A reconnect gives the open window another session, whose stored tabs are to come back too.
   * Before, nothing told the new session that the window shows, and it closed after a while.
   */
  @Test
  fun aNewSessionIsToldThatTheWindowShows() {
    var shown = 0
    val first = MutableStateFlow(SessionState(terminalsReady = true))
    val second = MutableStateFlow(SessionState())
    var states by mutableStateOf(first)
    showUi(100, 100, { TerminalWindowShown(states) { shown++ } }) {
      waitForIdle()
      assertEquals(1, shown)
      states = second
      waitForIdle()
      assertEquals(1, shown)
      second.value = SessionState(terminalsReady = true)
      waitForIdle()
      assertEquals(2, shown)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * On a Mac an alert focuses its button that isn't the default (`AlertDialog
   * .getPreferredFocusedComponent`), and Enter presses the focused button: it must not end the
   * process. Elsewhere the default, Terminate, has the focus.
   */
  @Test
  fun enterCancelsOnAMac() {
    val answers = mutableListOf<Boolean>()
    showUi(
      800,
      400,
      { TerminateProcessDialog(question("vim a")) { terminate, _ -> answers += terminate } },
    ) {
      waitForIdle()
      onNodeWithText(if (IS_MAC) "Cancel" else "Terminate").assertIsFocused()
      onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
      waitForIdle()
      assertEquals(listOf(!IS_MAC), answers)
    }
  }
}
