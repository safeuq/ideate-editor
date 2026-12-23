package io.github.safeuq.ideate.client.session.terminal

import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.ExitAnswer
import io.github.safeuq.ideate.client.session.ExitChoices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Closing tabs with running processes asks first, as JetBrains Client's `filterTabsToClose`.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminalCloseConfirmationTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * One question for all; Cancel still closes the tabs with nothing running.
   */
  @Test
  fun cancelKeepsOnlyTheRunningTabs() {
    val question = terminateQuestion(listOf("/a", "/vim", "/b"), mapOf("/vim" to "vim a"))
    assertEquals(
      TerminateQuestion(listOf("vim a"), listOf("/a", "/vim", "/b"), listOf("/a", "/b")),
      question,
    )
    assertNull(terminateQuestion(listOf("/a"), emptyMap()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * `ps` output: the shell's pid as a parent counts, as a process or as part of a number not.
   */
  @Test
  fun aChildOfTheShellIsARunningCommand() {
    assertTrue(hasChildProcesses(4711, " PPID   PID\n    1  4711\n 4711  4720\n"))
    assertFalse(hasChildProcesses(4711, " PPID   PID\n    1  4711\n47110  4720\n"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * "Don't ask again" is kept in Ideate's own store, beside the exit question's answers.
   */
  @Test
  fun doNotAskAgainIsKeptBesideTheExitAnswers() {
    var stored: String? = null
    val store =
      object : StoredText {
        override fun read() = stored

        override fun write(text: String) {
          stored = text
        }
      }
    ExitChoices.write(store, "stopOrKeep", ExitAnswer.SECONDARY)
    assertFalse(ExitChoices.terminatesSilently(store))
    ExitChoices.writeTerminateSilently(store)
    assertTrue(ExitChoices.terminatesSilently(store))
    assertEquals(ExitAnswer.SECONDARY, ExitChoices.read(store, "stopOrKeep"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The question goes away once every shell it asks about has ended, not at the first one.
   */
  @Test
  fun theQuestionClosesWithTheLastProcess() {
    fun path(id: String) = terminalEditorPath(id)
    fun tab(id: String) = TerminalTabState(id, id, TerminalScreen.EMPTY)
    val question =
      terminateQuestion(
        listOf(path("vim"), path("idle"), path("top")),
        mapOf(path("vim") to "vim a", path("top") to "top"),
      )!!
    assertFalse(question.isAnswered(listOf(tab("vim"), tab("idle"), tab("top"))))
    assertFalse(question.isAnswered(listOf(tab("idle"), tab("top"))))
    assertTrue(question.isAnswered(listOf(tab("idle"))))
  }
}
