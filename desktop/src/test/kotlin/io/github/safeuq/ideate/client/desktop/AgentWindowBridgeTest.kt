package io.github.safeuq.ideate.client.desktop

import java.io.StringWriter
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The stdio bridge: local answers, forwarding to a real server, and the not-running error. */
class AgentWindowBridgeTest {
  private val folder = createTempDirectory("agent-window-bridge")
  private val portFile = folder.resolve("agent-mcp.port")

  @Test
  fun `tools list is answered locally without a port file`() {
    val reply = bridge(request("tools/list"))
    assertEquals(AgentMcpServer().handle(request("tools/list")) + "\n", reply)
    assertTrue(""""name":"list_windows"""" in reply)
  }

  @Test
  fun `tools call without a port file says the app is not running`() {
    val reply = bridge(listWindows)
    assertTrue(""""isError":true""" in reply && AgentWindowBridge.NOT_RUNNING in reply, reply)
  }

  @Test
  fun `tools call is forwarded to the app's port`() {
    val httpServer = AgentMcpServer().start(0)
    try {
      Files.writeString(portFile, "${httpServer.address.port} ${ProcessHandle.current().pid()}")
      val reply = bridge(listWindows)
      assertTrue("No Ideate window is open" in reply, reply)
    } finally {
      httpServer.stop(0)
    }
  }

  @Test
  fun `a stale port file says the app is not running`() {
    val httpServer = AgentMcpServer().start(0)
    Files.writeString(portFile, "${httpServer.address.port} ${ProcessHandle.current().pid()}")
    httpServer.stop(0)
    assertTrue(AgentWindowBridge.NOT_RUNNING in bridge(listWindows))
  }

  @Test
  fun `a port file left by a killed app is not forwarded to another app on the same port`() {
    val otherApp = AgentMcpServer().start(0)
    try {
      val exited = ProcessBuilder("true").start().apply { waitFor() }.pid()
      Files.writeString(portFile, "${otherApp.address.port} $exited")
      assertTrue(AgentWindowBridge.NOT_RUNNING in bridge(listWindows))
    } finally {
      otherApp.stop(0)
    }
  }

  @Test
  fun `the port file holds the port and the process id`() {
    val file = folder.resolve("run/main/agent-mcp.port")
    writePortFile(file.toFile(), 51874, 98323)
    assertEquals("51874 98323", file.readText())
  }

  private fun bridge(vararg lines: String): String {
    val output = StringWriter()
    AgentWindowBridge(portFile).run(lines.joinToString("\n").reader().buffered(), output)
    return output.toString()
  }

  private val listWindows = request("tools/call", """{"name":"list_windows","arguments":{}}""")

  private fun request(method: String, params: String = "{}") =
    """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}"""
}
