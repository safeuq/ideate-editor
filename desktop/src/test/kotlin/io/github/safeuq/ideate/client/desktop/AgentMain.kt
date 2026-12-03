package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.composecontrol.AgentMcp

/**
 * The app with the agent MCP server (docs/client.md, "Agent MCP server"): `./gradlew
 * :desktop:hotRunAgentAsync`. The server comes from compose-control. It reads
 * `compose.control.port` (any free port when unset), `compose.control.portFile` (where the port and
 * this process's id are written, for `:desktop:agentWindowMcp`) and `compose.control.cursor`
 * (`false` hides the cursor).
 */
fun main(arguments: Array<String>) {
  AgentMcp.installFromProperties()
  io.github.safeuq.ideate.client.main(arguments)
}
