package io.github.safeuq.ideate.client.ssh

import io.github.safeuq.ideate.client.testing.LocalSshServer
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [SshPortForwarder] through a real `sshd` ([LocalSshServer]). */
class SshPortForwarderTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * After a network change the SSH connection is gone. The tunnel's end must be noticed, and the
   * same local port must lead to the backend again.
   */
  @Test
  fun aDeadConnectionIsOpenedAgain() = withServer {
    val port = forward().localPort
    Socket("127.0.0.1", port).use { tunnel ->
      assertEquals("one", tunnel.ask("one"))
      endConnections()
      assertNull(tunnel.answer(), "the tunnel must end with its connection")
    }
    assertEquals("two", askOnce(port, "two"))
    assertEquals("three", askOnce(port, "three"))
    endConnections()
    assertEquals("four", askOnce(port, "four"), "a second time")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * Without a network nothing is lost for good: the next try after it is back works.
   */
  @Test
  fun anUnreachableHostIsTriedAgain() = withServer {
    val forwarder = forward()
    stop()
    assertNull(askOnce(forwarder.localPort, "one"))
    assertNull(forwarder.refusal.value)
    start()
    assertEquals("two", askOnce(forwarder.localPort, "two"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * A connection that looks alive and never answers, as after a network change: given up after 10
   * s.
   */
  @Test
  fun aSilentConnectionIsReplaced() = withServer {
    val forwarder = forward()
    val silent = connections()
    try {
      silent.forEach { signal("STOP", it) }
      val started = System.nanoTime()
      assertEquals("one", askOnce(forwarder.localPort, "one"))
      val seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started)
      assertTrue(seconds in 9..20, "$seconds s")
    } finally {
      silent.forEach { signal("KILL", it) }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * The host refuses the log-in now: it is asked once, not every 4 s, which could lock the user
   * out.
   */
  @Test
  fun aRefusedLogInIsNotRepeated() = withServer {
    val forwarder = forward()
    acceptLogins(false)
    endConnections()
    assertNull(askOnce(forwarder.localPort, "one"))
    assertNotNull(forwarder.refusal.value)
    acceptLogins(true)
    assertNull(askOnce(forwarder.localPort, "two"), "asked again after the refusal")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * Another computer answers at the host's address: its key isn't the trusted one, so no log-in is
   * sent to it.
   */
  @Test
  fun anotherHostKeyIsRefused() = withServer {
    val forwarder = forward()
    stop()
    changeHostKey()
    start()
    assertNull(askOnce(forwarder.localPort, "one"))
    assertContains(assertNotNull(forwarder.refusal.value), "verif", ignoreCase = true)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * The backend doesn't listen (it has stopped): the host said so, and the SSH connection stays.
   */
  @Test
  fun aStoppedBackendKeepsTheConnection() = withServer {
    val forwarder = forward()
    val before = connections().map { it.pid() }
    stopEcho()
    assertNull(askOnce(forwarder.localPort, "one"))
    assertNull(forwarder.refusal.value)
    assertEquals(before, connections().map { it.pid() })
  }

  private fun withServer(test: LocalSshServer.() -> Unit) = LocalSshServer().use { it.test() }
}
