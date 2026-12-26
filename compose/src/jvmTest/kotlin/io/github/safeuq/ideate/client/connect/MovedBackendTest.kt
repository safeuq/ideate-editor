package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.ssh.HostStatus
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.ssh.SshHostEntry
import io.github.safeuq.ideate.client.testing.LocalSshServer
import io.github.safeuq.ideate.client.testing.MemorySecrets
import io.github.safeuq.ideate.client.testing.MemoryText
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class MovedBackendTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/540
   *
   * A backend on an SSH host is restarted and listens on another port. The old connection was tried
   * again without an end. Now the host is asked, and the project is opened again with the new link.
   * While the host names the old port, or no backend (it may be starting), nothing changes.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * Both links come from the same account of the same host, so they have the same origin.
   */
  @Test
  fun aBackendOnAnotherPortIsFollowed() =
    LocalSshServer().use { server ->
      followsTheBackend(server.origin(), server::asHost)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/683
   *
   * The same for a project opened from This device, where this computer is asked and there is no
   * tunnel.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * Both links have this computer's origin.
   */
  @Test
  fun aBackendOfThisDeviceIsFollowed() =
    followsTheBackend("this-computer") { host ->
      localEntry to
        SshSetup(
          hosts = MemoryText(),
          knownHosts = MemoryText(),
          hiddenProjects = MemoryText(),
          secrets = MemorySecrets(),
          openSsh = { null },
          remoteHostFor = { error("No SSH in this test") },
          deviceName = "desktop",
          localHost = {
            object : RemoteHost by host {
              override val origin = "this-computer"
            }
          },
        )
    }

  private fun followsTheBackend(
    origin: String?,
    hostSetup: (RemoteHost) -> Pair<SshHostEntry, SshSetup>,
  ) {
    val statuses = AtomicInteger()
    var link: String? = "tcp://127.0.0.1:18301#jt=first&fp=AB"
    val host =
      java.lang.reflect.Proxy.newProxyInstance(
        RemoteHost::class.java.classLoader,
        arrayOf(RemoteHost::class.java),
      ) { _, method, _ ->
        if (method.name == "getOrigin") return@newProxyInstance null
        check(method.name == "status") { "Not expected: ${method.name}" }
        statuses.incrementAndGet()
        link?.let {
          HostStatus(1, IDE, true, false, it, listOf(HostStatus.Project(PROJECT, it, false)))
        }
      } as RemoteHost
    val (entry, setup) = hostSetup(host)
    val main = StandardTestDispatcher()
    Dispatchers.setMain(main)
    val controller = testConnectController(ssh = setup)
    val tokens = CopyOnWriteArrayList<String>()
    val origins = CopyOnWriteArrayList<String?>()
    controller.newSession =
      { link, openFile, identity, savedEditors, project, inForeground, onProjectSwitch, onAccepted
        ->
        origins += link.origin
        tokens += link.joinToken
        onAccepted(ClientCertificate.create(link, "test"))
        ClientSession(
          link,
          openFile,
          identity,
          savedEditors,
          project,
          inForeground = inForeground,
          onProjectSwitch = onProjectSwitch,
          onAccepted = onAccepted,
        )
      }
    fun waitFor(what: String, met: () -> Boolean) {
      repeat(200) {
        main.scheduler.advanceTimeBy(1_000)
        main.scheduler.runCurrent()
        if (met()) return
        Thread.sleep(20)
      }
      throw AssertionError("not seen: $what; tokens $tokens, asked ${statuses.get()} times")
    }
    try {
      val actions = assertNotNull(controller.actions.ssh)
      actions.openProject(entry, RecentProject(PROJECT, IDE, 1000, true))
      waitFor("the project") { tokens.size == 1 }
      val session = assertNotNull(controller.session)
      // As the editor window does while the connection is down.
      val limit = CoroutineScope(main).launch { controller.limitResume(session) }

      for (same in listOf(link, null)) {
        link = same
        val asked = statuses.get()
        waitFor("two questions to the host") { statuses.get() >= asked + 2 }
        assertTrue(limit.isActive)
        assertSame(session, controller.session)
      }

      link = "tcp://127.0.0.1:18302#jt=second&fp=CD"
      waitFor("the project again") { tokens.size == 2 }
      assertEquals(listOf("first", "second"), tokens)
      assertEquals(listOf(origin, origin), origins)
      assertNotSame(session, assertNotNull(controller.session))
    } finally {
      controller.close()
      Dispatchers.resetMain()
    }
  }

  private companion object {
    const val IDE = "/opt/idea"
    const val PROJECT = "/work/alpha"
  }
}
