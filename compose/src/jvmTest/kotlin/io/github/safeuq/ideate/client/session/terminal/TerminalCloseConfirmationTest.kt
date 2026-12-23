package io.github.safeuq.ideate.client.session.terminal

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
}
