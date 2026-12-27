package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.closedProjectMessage
import io.github.safeuq.ideate.client.connection.JoinLink
import kotlin.test.Test
import kotlin.test.assertEquals

/** Row 118: a start-up step that throws marks the session failed and the throw stays inside. */
class StartStepTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/228
   *
   * Failed step sets start failure.
   */
  @Test
  fun failedStepSetsStartFailure() {
    val link = JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1")
    val session = ClientSession(link, initialFile = null)
    try {
      session.runStartStep("createModels") { throw IllegalStateException("two keymaps") }
      assertEquals(
        "createModels: java.lang.IllegalStateException: two keymaps",
        session.state.value.connectionState.startFailure,
      )
      // ConnectController.projectFailed closes the project with JetBrains Client's message.
      assertEquals("Project closed: beta", closedProjectMessage("/work/beta/").title)
    } finally {
      session.stop()
    }
  }
}
