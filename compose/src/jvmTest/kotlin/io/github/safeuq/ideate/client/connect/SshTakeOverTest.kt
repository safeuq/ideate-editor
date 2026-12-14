package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ssh.HostStatus
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SshTakeOverTest {
  private fun status(connected: Boolean) =
    HostStatus(
      appPid = 4242,
      idePath = "/opt/idea",
      unattendedMode = true,
      backendUnresponsive = false,
      joinLink = null,
      projects = listOf(HostStatus.Project("/work/alpha", "tcp://127.0.0.1:5990#jt=x", connected)),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/13
   *
   * An SSH host's running backend with another client connected asks "Take over?" first; one
   * without, or one this connection started, does not.
   */
  @Test
  fun aRunningBackendWithAnotherClientAsksFirst() {
    assertTrue(otherClientConnected(wasRunning = true, status(connected = true), "/work/alpha"))
    assertFalse(otherClientConnected(wasRunning = true, status(connected = false), "/work/alpha"))
    assertFalse(otherClientConnected(wasRunning = false, status(connected = true), "/work/alpha"))
  }
}
