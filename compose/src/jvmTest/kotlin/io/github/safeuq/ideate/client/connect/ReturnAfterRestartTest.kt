package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ConnectionCertificates
import io.github.safeuq.ideate.client.session.keyManagers
import io.github.safeuq.ideate.client.ssh.HostStatus
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.testing.MemorySecrets
import io.github.safeuq.ideate.client.testing.MemoryText
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ReturnAfterRestartTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/567
   *
   * Save and restart: the backend comes back on its port with another certificate and another
   * token. A project opened from a host page (SSH or This device) asks its host for the new link
   * and is shown again without the user.
   */
  @Test
  fun aProjectOpenedOnAHostComesBackAfterARestart() {
    val certificates = ConnectionCertificates.generateCertificates()
    val restarted =
      SSLContext.getInstance("TLSv1.3")
        .apply {
          init(
            keyManagers(certificates.serverCertificatePem, certificates.serverPrivateKeyPem),
            null,
            null,
          )
        }
        .serverSocketFactory
        .createServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
    thread(isDaemon = true) {
      while (true) {
        val socket = runCatching { restarted.accept() as SSLSocket }.getOrNull() ?: return@thread
        runCatching { socket.use { it.startHandshake() } }
      }
    }
    var token = "first"
    val host =
      java.lang.reflect.Proxy.newProxyInstance(
        RemoteHost::class.java.classLoader,
        arrayOf(RemoteHost::class.java),
      ) { _, method, _ ->
        if (method.name == "getOrigin") return@newProxyInstance null
        check(method.name == "status") { "Not expected: ${method.name}" }
        val link = "tcp://127.0.0.1:${restarted.localPort}#jt=$token&fp=AB"
        HostStatus(1, IDE, true, false, link, listOf(HostStatus.Project(PROJECT, link, false)))
      } as RemoteHost
    val main = StandardTestDispatcher()
    Dispatchers.setMain(main)
    val controller =
      testConnectController(
        ssh =
          SshSetup(
            hosts = MemoryText(),
            knownHosts = MemoryText(),
            hiddenProjects = MemoryText(),
            secrets = MemorySecrets(),
            openSsh = { null },
            remoteHostFor = { error("No SSH in this test") },
            deviceName = "desktop",
            localHost = { host },
          ),
      )
    val tokens = CopyOnWriteArrayList<String>()
    controller.newSession =
      { link, openFile, identity, savedEditors, project, inForeground, onProjectSwitch, onAccepted
        ->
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
    fun waitFor(count: Int) =
      repeat(100) {
        main.scheduler.advanceUntilIdle()
        if (tokens.size >= count) return@repeat
        Thread.sleep(50)
      }
    try {
      val actions = assertNotNull(controller.actions.ssh)
      actions.openProject(localEntry, RecentProject(PROJECT, IDE, 1000, true))
      waitFor(1)
      assertEquals(listOf("first"), tokens)

      token = "second"
      controller.connectionLost("Connection reset")
      waitFor(2)
      assertEquals(listOf("first", "second"), tokens)
      assertNotNull(controller.session)
    } finally {
      controller.close()
      restarted.close()
      Dispatchers.resetMain()
    }
  }

  private companion object {
    const val IDE = "/Applications/IntelliJ IDEA.app"
    const val PROJECT = "/work/alpha"
  }
}
