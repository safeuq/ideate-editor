package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

/** The events as a 263.7307.200 backend sent them for `Main`, shortened. */
class DebugSessionsTest {
  private fun event(name: String, rest: String) =
    Json.parseToJsonElement(
      """{"type":"com.intellij.platform.debugger.impl.rpc.XDebuggerManagerSessionEvent.$name",$rest}""",
    )

  /**
   * Debug started the program and Ideate stayed silent.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun aStartedSessionIsAnnounced() {
    val started = event("ProcessStarted", """"sessionDto":{"id":{"uid":9},"sessionName":"Main"}""")
    assertEquals(
      "Debugging Main. Ideate can't show debug sessions yet",
      startedDebugSession(started)?.let(::debugSessionNotice),
    )
  }

  /**
   * The end of a session, and the switch to it, are not a new one.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   */
  @Test
  fun theOtherEventsAreNot() {
    assertNull(startedDebugSession(event("ProcessStopped", """"sessionId":{"uid":9}""")))
    assertNull(
      startedDebugSession(
        event("CurrentSessionChanged", """"previousSession":null,"currentSession":{"uid":9}"""),
      ),
    )
  }
}
