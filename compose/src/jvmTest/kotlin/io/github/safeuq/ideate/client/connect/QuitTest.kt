package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Quitting the app (Cmd+Q, the connections window's close button). */
@OptIn(ExperimentalCoroutinesApi::class)
class QuitTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * The app exits only once the connection has ended: that happens on a daemon thread, which died
   * with the app before the backend was told.
   */
  @Test
  fun theAppExitsAfterTheConnectionEnded() {
    val ended = CountDownLatch(1)
    quit(
      onConnectionEnd = {
        Thread.sleep(300)
        ended.countDown()
      },
    ) { exited ->
      assertTrue(exited.await(10, TimeUnit.SECONDS), "the app exits")
      assertEquals(0, ended.count, "the connection had ended")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * A connection that can't end (a dead backend, no network) doesn't keep the app from quitting.
   */
  @Test
  fun aStuckConnectionDoesNotBlockTheQuit() {
    val release = CountDownLatch(1)
    try {
      quit(onConnectionEnd = { release.await(30, TimeUnit.SECONDS) }) { exited ->
        assertFalse(exited.await(500, TimeUnit.MILLISECONDS), "it waits for the connection first")
        assertTrue(exited.await(10, TimeUnit.SECONDS), "the app exits all the same")
      }
    } finally {
      release.countDown()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1005
   *
   * The project was left just before, so none is shown, but its connection is still ending.
   */
  @Test
  fun rightAfterLeavingTheAppExitsAfterTheConnectionEnded() {
    val ended = CountDownLatch(1)
    quit(
      leavesFirst = true,
      onConnectionEnd = {
        Thread.sleep(300)
        ended.countDown()
      },
    ) { exited ->
      assertTrue(exited.await(10, TimeUnit.SECONDS), "the app exits")
      assertEquals(0, ended.count, "the connection had ended")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1005
   *
   * No window is left by then, so a connection that can't end delays the exit by a second at most.
   */
  @Test
  fun rightAfterLeavingAStuckConnectionDelaysTheQuitByASecond() {
    val release = CountDownLatch(1)
    try {
      quit(leavesFirst = true, onConnectionEnd = { release.await(30, TimeUnit.SECONDS) }) { exited
        ->
        assertFalse(exited.await(500, TimeUnit.MILLISECONDS), "it waits for the connection first")
        assertTrue(exited.await(3, TimeUnit.SECONDS), "the app exits all the same")
      }
    } finally {
      release.countDown()
    }
  }

  private fun quit(
    leavesFirst: Boolean = false,
    onConnectionEnd: () -> Unit,
    check: (exited: CountDownLatch) -> Unit,
  ) {
    val main = StandardTestDispatcher()
    Dispatchers.setMain(main)
    val controller = testConnectController()
    controller.newSession =
      { link, openFile, identity, savedEditors, project, inForeground, onProjectSwitch, onAccepted
        ->
        val session =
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
        session.connection.lifetime.onTermination(onConnectionEnd)
        onAccepted(ClientCertificate.create(link, "test"))
        session
      }
    try {
      controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
      main.scheduler.advanceUntilIdle()
      assertNotNull(controller.session, "the link is accepted")
      if (leavesFirst) controller.leave()
      val exited = CountDownLatch(1)
      controller.quit { exited.countDown() }
      main.scheduler.advanceUntilIdle()
      check(exited)
    } finally {
      controller.close()
      Dispatchers.resetMain()
    }
  }
}
