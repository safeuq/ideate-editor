package io.github.safeuq.ideate.client.desktop

import java.io.File

/**
 * The app with the agent MCP server (docs/client.md, "Agent MCP server"): `./gradlew
 * :desktop:hotRunAgentAsync`. Port from `ideate.agent.mcp.port`, any free port when unset. The port
 * and this process's id are written to the file `ideate.agent.mcp.portFile` names (when set) and
 * the file is deleted on exit; `:desktop:agentWindowMcp` reads it.
 */
fun main(arguments: Array<String>) {
  val port = AgentMcp.install(System.getProperty("ideate.agent.mcp.port")?.toInt() ?: 0)
  System.getProperty("ideate.agent.mcp.portFile")?.let {
    writePortFile(File(it), port, ProcessHandle.current().pid())
  }
  io.github.safeuq.ideate.client.main(arguments)
}

/**
 * Writes "<port> <process id>" into [portFile], e.g. `51874 98323`, and deletes the file when the
 * JVM exits. The process id lets the bridge tell a file left by a killed app (`kill -9` skips the
 * delete) from a live one, so it never forwards to another app that later got the same port.
 */
fun writePortFile(portFile: File, port: Int, processId: Long) {
  portFile.parentFile.mkdirs()
  portFile.writeText("$port $processId")
  portFile.deleteOnExit()
}
