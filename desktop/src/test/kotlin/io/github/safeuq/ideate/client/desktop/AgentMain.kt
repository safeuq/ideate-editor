package io.github.safeuq.ideate.client.desktop

import java.io.File

/**
 * The app with the agent MCP server (docs/client.md, "Agent MCP server"): `./gradlew
 * :desktop:hotRunAgentAsync`. Port from `ideate.agent.mcp.port`, any free port when unset. The port
 * is written to the file `ideate.agent.mcp.portFile` names (when set) and the file is deleted on
 * exit; `:desktop:agentWindowMcp` reads it.
 */
fun main(arguments: Array<String>) {
  val port = AgentMcp.install(System.getProperty("ideate.agent.mcp.port")?.toInt() ?: 0)
  System.getProperty("ideate.agent.mcp.portFile")?.let { writePortFile(File(it), port) }
  io.github.safeuq.ideate.client.main(arguments)
}

/** Writes [port] (just the number) into [portFile] and deletes the file when the JVM exits. */
fun writePortFile(portFile: File, port: Int) {
  portFile.parentFile.mkdirs()
  portFile.writeText(port.toString())
  portFile.deleteOnExit()
}
