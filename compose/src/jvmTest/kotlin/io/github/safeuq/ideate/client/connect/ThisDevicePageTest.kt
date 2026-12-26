package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ssh.HostProjects
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.testing.MemorySecrets
import io.github.safeuq.ideate.client.testing.MemoryText
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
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
  fun thisComputersProjectsShow() =
    withController({ ProjectDetails() }) { controller ->
      controller.refresh()
      waitUntil { controller.state.local?.phase == SshHostView.Phase.READY }
      assertEquals(listOf(recent), controller.state.local?.projects)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * A project on a folder that doesn't answer still shows, and the next refresh doesn't ask for it
   * again. Its branch follows once the folder answers.
   */
  @Test
  fun aSlowFolderDoesNotHoldBackTheList() {
    val folderAnswers = CountDownLatch(1)
    val asked = AtomicInteger()
    withController(
      {
        asked.incrementAndGet()
        folderAnswers.await()
        ProjectDetails(branch = "main")
      },
    ) { controller ->
      repeat(2) {
        controller.refresh()
        waitUntil { controller.state.local?.projects == listOf(recent) }
      }
      Thread.sleep(200) // the second refresh ends in the background
      assertEquals(1, asked.get())
      assertEquals(emptyMap(), controller.state.localDetails)
      folderAnswers.countDown()
      waitUntil { controller.state.localDetails.isNotEmpty() }
      assertEquals("main", controller.state.localDetails[recent.projectPath]?.branch)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * A project whose folder can't be read keeps its row, without a message, and the next refreshes
   * don't try it again.
   */
  @Test
  fun anUnreadableFolderIsAskedOnce() {
    val asked = AtomicInteger()
    withController({ asked.incrementAndGet().let { null } }) { controller ->
      repeat(3) {
        controller.refresh()
        waitUntil { asked.get() > 0 }
        Thread.sleep(100) // the refresh ends in the background
      }
      assertEquals(1, asked.get())
      assertEquals(listOf(recent), controller.state.local?.projects)
      assertEquals(emptyMap(), controller.state.localDetails)
      assertEquals(null, controller.state.message)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/644
   *
   * The list comes with what the folders that answer have said, so a gone one never shows.
   */
  @Test
  fun aGoneFolderIsKnownWhenTheListShows() =
    withController({ ProjectDetails(isGone = true) }) { controller ->
      controller.refresh()
      waitUntil { controller.state.local?.projects == listOf(recent) }
      assertEquals(true, controller.state.localDetails[recent.projectPath]?.isGone)
    }

  private fun waitUntil(condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 5_000
    while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
  }

  private fun withController(
    projectDetails: (String) -> ProjectDetails?,
    check: (SshController) -> Unit,
  ) {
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
          projectDetails = projectDetails,
        ),
        connect = { _, _, _, _, _, _ -> },
      )
    try {
      check(controller)
    } finally {
      controller.close()
      waitForBackgroundWork()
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
