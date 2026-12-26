package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.ssh.ExecResult
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalShellTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * After a restart of a backend opened from This device, Ideate asked again although the answer
   * was "Always Allow for This Backend": its link had no origin.
   */
  @Test
  fun thisComputerHasAnOrigin() {
    val answer = ExecResult(0, "@@OS@@\tDarwin arm64\n@@DIR@@\t/made-up/RemoteDev\n", "")
    assertEquals("this-computer", LocalShell.host { answer }.origin)
  }
}
