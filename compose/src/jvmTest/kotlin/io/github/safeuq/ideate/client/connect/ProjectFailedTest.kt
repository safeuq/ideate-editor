package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** ConnectController.projectFailed's decision and its wait (rows 125-127). */
class ProjectFailedTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/319
   *
   * Row 125: a second failure adds its message; the first one stays to be read.
   */
  @Test
  fun twoFailuresKeepBothMessages() {
    val open = listOf("/work/alpha", "/work/beta", "/work/gamma")
    val first =
      failureStep("/work/beta", false, null, false, open, "/work/alpha", emptyList())
        as FailureStep.Close
    val second =
      failureStep("/work/gamma", false, null, false, open, "/work/alpha", first.closed)
        as FailureStep.Close
    assertEquals(
      listOf("Project closed: beta", "Project closed: gamma"),
      second.closed.map { it.title },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/318
   *
   * Row 126: the first session's own project was closed; the screen goes to one still open.
   */
  @Test
  fun aShownFailureSwitchesToAProjectStillOpen() {
    val step =
      failureStep(
        failedPath = "/work/gamma",
        failedIsFirst = false,
        firstName = null,
        failedShown = true,
        openProjects = listOf("/work/beta", "/work/gamma"),
        openerShown = "/work/alpha",
        queued = emptyList(),
      )
    assertEquals("/work/beta", (step as FailureStep.Close).switchTo)
    // The first session's project still open is the one shown, as before.
    assertEquals(
      "/work/alpha",
      (failureStep(
          "/work/gamma",
          false,
          null,
          true,
          listOf("/work/beta", "/work/alpha"),
          "/work/alpha",
          emptyList(),
        )
          as FailureStep.Close)
        .switchTo,
    )
    // Nothing else open: back to the connect page with the message.
    assertTrue(
      failureStep(
        "/work/gamma",
        false,
        null,
        true,
        listOf("/work/gamma"),
        "/work/alpha",
        emptyList(),
      )
        is FailureStep.Leave,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/317
   *
   * Row 127: the wait for a start failure ends when the session stops.
   */
  @Test
  fun theStartFailureWaitEndsWithTheSession() {
    val session =
      ClientSession(
        JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1"),
        initialFile = null,
      )
    val wait = session.onStartFailure(CoroutineScope(Dispatchers.Default)) {}
    session.stop()
    runBlocking { withTimeout(2_000) { wait.join() } }
    assertTrue(wait.isCancelled, "the wait still holds the stopped session")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/308
   *
   * Row 141: the wait is the caller's scope's child, so cancelling the scope ends it too.
   */
  @Test
  fun theStartFailureWaitEndsWithItsScope() {
    val session =
      ClientSession(
        JoinLink("127.0.0.1", 1, "token", "AB", "tcp://127.0.0.1:1"),
        initialFile = null,
      )
    try {
      val scope = CoroutineScope(Dispatchers.Default)
      val wait = session.onStartFailure(scope) {}
      scope.cancel()
      runBlocking { withTimeout(2_000) { wait.join() } }
      assertTrue(wait.isCancelled, "the wait outlived its scope")
    } finally {
      session.stop()
    }
  }
}
