package io.github.safeuq.ideate.client.session.terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class TerminalPortsTest {
  /**
   * Two tabs share what is forwarded, each shows only its own ports in order, and a forwarding
   * outlives its program.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/493
   */
  @Test
  fun tabsShareTheForwardedPorts() {
    val changes = mutableListOf<String?>()
    val ports = TerminalPorts { changes += it }
    ports.opened("first", setOf(9000, 8080))
    ports.opened("second", setOf(8080))
    ports.onEvent(event("PortAdded", ""","localPort":8081"""))

    assertEquals(listOf(TerminalPort(8080, 8081), TerminalPort(9000)), ports.of("first"))
    assertEquals(listOf(TerminalPort(8080, 8081)), ports.of("second"))
    assertEquals(listOf("first", "second", null), changes)

    ports.opened("first", emptySet())
    assertEquals(emptyList(), ports.of("first"))
    ports.opened("first", setOf(8080))
    assertEquals(listOf(TerminalPort(8080, 8081)), ports.of("first"))

    ports.onEvent(event("PortRemoved"))
    assertEquals(listOf(TerminalPort(8080)), ports.of("first"))
    ports.tabClosed("first")
    assertEquals(emptyList(), ports.of("first"))
  }

  private fun event(name: String, more: String = "") =
    Json.parseToJsonElement(
      """{"type":"TerminalPortForwardingEvent.$name","remotePort":8080$more}""",
    )
}
