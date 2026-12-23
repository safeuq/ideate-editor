package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ssh.HostProjects
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.testing.MemorySecrets
import io.github.safeuq.ideate.client.testing.MemoryText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ThisDevicePageTest {
  private val recent =
    RecentProject("/Users/me/work/alpha", "/Applications/IntelliJ IDEA.app", 1000, false)

  /** This computer: only its recent projects and home are asked for. */
  private val thisComputer =
    object : RemoteHost by unused() {
      override fun projectsAndIdes() = HostProjects(listOf(recent), emptyList())

      override fun home() = "/Users/me"
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/147
   *
   * On the desktop the This device page shows this computer's IDE projects, read from its own
   * IntelliJ (recentProjects.xml through the same scripts as an SSH host).
   */
  @Test
  fun thisComputersProjectsShow() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val controller =
      SshController(
        SshSetup(
          hosts = MemoryText(),
          knownHosts = MemoryText(),
          hiddenProjects = MemoryText(),
          secrets = MemorySecrets(),
          openSsh = { null },
          remoteHostFor = { error("No SSH in this test") },
          deviceName = "desktop",
          localHost = { thisComputer },
        ),
        connect = { _, _, _, _ -> },
      )
    try {
      controller.refresh()
      val deadline = System.currentTimeMillis() + 5_000
      while (
        controller.state.local?.phase != SshHostView.Phase.READY &&
          System.currentTimeMillis() < deadline
      ) Thread.sleep(20)
      assertEquals(listOf(recent), controller.state.local?.projects)
    } finally {
      controller.close()
      Dispatchers.resetMain()
    }
  }

  private companion object {
    /** Every other [RemoteHost] call fails the test. */
    fun unused(): RemoteHost =
      java.lang.reflect.Proxy.newProxyInstance(
        RemoteHost::class.java.classLoader,
        arrayOf(RemoteHost::class.java),
      ) { _, method, _ ->
        error("Not expected: ${method.name}")
      } as RemoteHost
  }
}
