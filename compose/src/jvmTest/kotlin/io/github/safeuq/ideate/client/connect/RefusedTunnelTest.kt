package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.testing.LocalSshServer
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class RefusedTunnelTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/519
   *
   * While the host may take the SSH connection back, resuming goes on without an end. When it
   * refuses the log-in, the session ends at once and the connect screen says so, without tries that
   * can't work for 2 minutes.
   */
  @Test
  fun aRefusedLogInEndsTheSession() =
    LocalSshServer().use { server ->
      val main = StandardTestDispatcher()
      Dispatchers.setMain(main)
      val controller = testConnectController()
      controller.newSession =
        { link, openFile, identity, savedEditors, project, inForeground, onProjectSwitch, onAccepted
          ->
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
      try {
        val tunnel = server.forward()
        controller.connectSsh(
          "tcp://127.0.0.1:${tunnel.localPort}#jt=e29d662f&fp=A7FD8A50",
          "/work/alpha",
          "me@mac",
          tunnel,
        )
        runTest(main) {
          testScheduler.advanceUntilIdle()
          val session = assertNotNull(controller.session)
          val limit = launch { controller.limitResume(session) }
          testScheduler.advanceTimeBy(10 * 60_000)
          assertTrue(limit.isActive, "10 minutes without a network don't end it")

          server.acceptLogins(false)
          server.endConnections()
          assertNull(server.askOnce(tunnel.localPort, "one"))
          testScheduler.advanceUntilIdle()
          assertTrue(limit.isCompleted, "the refusal ends it")

          controller.connectionLost("No connection to IDE Backend")
          testScheduler.advanceUntilIdle()
          assertNull(controller.session)
          assertNull(controller.reconnecting)
          assertContains(assertNotNull(controller.screenState().message).text, "SSH page")
        }
      } finally {
        controller.close()
        Dispatchers.resetMain()
      }
    }
}
