package io.github.safeuq.ideate.client.ssh

import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.LocalSshServer
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * A session through a real SSH tunnel to a live backend on this computer. Skipped unless
 * `DRIVER_LINK` and `DRIVER_FILE` (a file of the backend's project) are set.
 */
class SshTunnelLiveTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * The SSH connection ends and the host is away for 20 s, while the user types: the same session
   * goes on and the backend has the text once.
   */
  @Test
  fun theSessionResumesThroughANewConnection() {
    val link = System.getenv("DRIVER_LINK")
    val path = System.getenv("DRIVER_FILE")
    assumeTrue(link != null && path != null, "DRIVER_LINK or DRIVER_FILE is not set")
    val direct = JoinLink.parse(requireNotNull(link))
    val file = File(requireNotNull(path))
    val before = file.readText()
    LocalSshServer().use { server ->
      val tunnel = server.forward(direct.port)
      val local = "tcp://127.0.0.1:${tunnel.localPort}#" + link.substringAfter('#')
      val session = ClientSession(JoinLink.parse(local), initialFile = null)
      fun text() =
        session.state.value.let { state ->
          state.editors.firstOrNull { it.path == state.selectedEditor }?.text.orEmpty()
        }
      fun poll(what: String, seconds: Long = 60, condition: () -> Boolean) {
        val start = System.nanoTime()
        while (!condition()) {
          check(System.nanoTime() - start < seconds * 1_000_000_000) { "timed out: $what" }
          Thread.sleep(10)
        }
        println("[519] $what after ${(System.nanoTime() - start) / 1_000_000} ms")
      }
      session.start()
      try {
        poll("project") { session.logLines.value.any { it.endsWith(") added") } }
        session.open(path)
        poll("text") { text() == before }
        Thread.sleep(3_000)
        server.stop()
        poll("disconnected") { session.state.value.connectionState.disconnected }
        "// away ".forEach(session::type)
        Thread.sleep(20_000)
        server.start()
        poll("connected") { !session.state.value.connectionState.disconnected }
        assertNull(session.state.value.connectionState.connectionLost)
        assertEquals("// away $before", text())
        session.runEditorAction(listOf("SaveAll"))
        poll("saved") { file.readText() != before }
        assertEquals("// away $before", file.readText())
      } finally {
        session.stop()
        file.writeText(before)
      }
    }
  }
}
