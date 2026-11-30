package io.github.safeuq.ideate.client.desktop

/**
 * The app with the agent MCP server (docs/client.md, "Agent MCP server"): `./gradlew
 * :desktop:hotRunAgentAsync`. Port from `ideate.agent.mcp.port`, 5979 when unset.
 */
fun main(arguments: Array<String>) {
  AgentMcp.install(System.getProperty("ideate.agent.mcp.port")?.toInt() ?: 5979)
  io.github.safeuq.ideate.client.main(arguments)
}
