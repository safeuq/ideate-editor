package io.github.safeuq.ideate.client.session.terminal

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * IntelliJ's `PortForwardingState`: a program in the terminal listens on [remotePort] of the
 * backend's machine; with [localPort] that is reachable on this device under that number.
 */
data class TerminalPort(val remotePort: Int, val localPort: Int? = null)

/**
 * The ports of a project's terminals, as `PortForwardingViewModel` and
 * `TerminalPortForwardingManager` keep them: which are open is each tab's own, which are forwarded
 * is shared by all tabs. A forwarding stays when its program ends, so a restarted program is
 * reachable again at once. Called from any thread; [changed] gets a tab's id, null for all.
 */
internal class TerminalPorts(private val changed: TerminalPorts.(tabId: String?) -> Unit) {
  private val open = ConcurrentHashMap<String, Set<Int>>()
  private val forwarded = ConcurrentHashMap<Int, Int>()

  /** What the bar of tab [tabId] shows, sorted by the remote port. */
  fun of(tabId: String): List<TerminalPort> =
    open[tabId].orEmpty().sorted().map { TerminalPort(it, forwarded[it]) }

  fun opened(tabId: String, ports: Set<Int>) {
    open[tabId] = ports
    changed(tabId)
  }

  fun tabClosed(tabId: String) {
    open.remove(tabId)
  }

  /**
   * A `TerminalPortForwardingEvent`, e.g. `{"type": "….PortAdded", "remotePort": 8080, "localPort":
   * 8081}` or `{"type": "….PortRemoved", "remotePort": 8080}`.
   */
  fun onEvent(event: JsonElement) {
    val fields = event.jsonObject
    val remotePort = fields.getValue("remotePort").jsonPrimitive.int
    val localPort = fields["localPort"]?.jsonPrimitive?.int
    if (localPort != null) forwarded[remotePort] = localPort else forwarded.remove(remotePort)
    changed(null)
  }
}
