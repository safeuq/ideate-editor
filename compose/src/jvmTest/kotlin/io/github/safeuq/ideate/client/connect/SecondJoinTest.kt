package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.OpenProject
import io.github.safeuq.ideate.client.ui.dialog.MessageKind
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class SecondJoinTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/457
   *
   * A link that fails while a session is open leaves that session open, as JetBrains Client keeps
   * its window when a second join to the same backend is declined; it ended the open session.
   */
  @Test
  fun aFailedLinkKeepsTheOpenSession() {
    val main = StandardTestDispatcher()
    Dispatchers.setMain(main)
    val nothingListens = ServerSocket(0).use { it.localPort }
    val controller = testConnectController()
    // The first link's backend accepts at once; the second link's port has nothing listening.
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
        if (link.port == 1) onAccepted(ClientCertificate.create(link, "test"))
        session
      }
    try {
      controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
      main.scheduler.advanceUntilIdle()
      val open = assertNotNull(controller.session, "the first link is accepted")

      controller.connectLink(
        "tcp://127.0.0.1:$nothingListens#jt=e29d662f&fp=A7FD8A50",
        openFile = null,
      )
      // The second session fails on its connect thread; its failure reaches the main dispatcher.
      repeat(50) {
        if (controller.joinFailed != null) return@repeat
        Thread.sleep(100)
        main.scheduler.advanceUntilIdle()
      }

      val failed = assertNotNull(controller.joinFailed, "the failed link is reported")
      assertEquals("Remote Development", failed.title)
      assertEquals(MessageKind.INFORMATION, failed.kind)
      assertNull(controller.screenState().message, "nothing waits on the hidden connect screen")
      assertSame(open, controller.session, "the open session stays")
      assertNull(controller.screenState().opening, "no connecting progress is left")
    } finally {
      controller.close()
      Dispatchers.resetMain()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/487
   *
   * The open session's link sent again connects as a new client, as each JetBrains Client does.
   * With the open session's identity the backend ended that session's wire before declining the
   * link. Once the session is closed, its identity is used again.
   */
  @Test
  fun theOpenSessionsLinkConnectsAsAnotherClient() = acceptingEveryLink { controller, joins ->
    val link = "tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50"
    controller.connectLink(link, openFile = null)
    main.scheduler.advanceUntilIdle()
    controller.connectLink(link, openFile = null)
    main.scheduler.advanceUntilIdle()
    assertEquals(2, joins.size)
    assertNull(joins[1].identity, "a new identity for the second client")

    controller.leave()
    controller.connectLink(link, openFile = null)
    assertEquals(joins[1].accepted.encode(), assertNotNull(joins[2].identity).encode())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/458
   *
   * One window shows one connection: when another link is accepted, the connection it replaces
   * ends. It stayed connected with no screen, out of reach of [ConnectController.close].
   */
  @Test
  fun anAcceptedLinkEndsTheConnectionBefore() = acceptingEveryLink { controller, joins ->
    controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
    main.scheduler.advanceUntilIdle()
    val ended = CountDownLatch(1)
    joins[0].session.connection.lifetime.onTermination { ended.countDown() }
    assertSame(joins[0].session, controller.session)

    controller.connectLink("tcp://127.0.0.1:2#jt=e29d662f&fp=A7FD8A50", openFile = null)
    assertEquals(1, ended.count, "the first stays until the second is accepted")
    main.scheduler.advanceUntilIdle()

    assertSame(joins[1].session, controller.session)
    assertTrue(ended.await(5, TimeUnit.SECONDS), "the first connection ended")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/663
   *
   * Leaving ends the connection, so the backend puts its own theme and keymap back before the
   * connect page's Stop can end it with ours still set.
   */
  @Test
  fun leavingEndsTheConnection() = acceptingEveryLink { controller, joins ->
    controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
    main.scheduler.advanceUntilIdle()
    val ended = CountDownLatch(1)
    joins[0].session.connection.lifetime.onTermination { ended.countDown() }

    controller.leave()
    assertTrue(ended.await(5, TimeUnit.SECONDS))
  }

  private val threeProjects = listOf("alpha", "beta", "gamma").map { OpenProject(it, "/work/$it") }

  private fun ConnectController.rows() = screenState().history.map { it.name to it.project }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * A link's backend with three open projects gets three rows, the shown project's first; only the
   * connection's first project was listed.
   */
  @Test
  fun everyOpenProjectOfALinkHasARow() = acceptingEveryLink { controller, joins ->
    controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
    main.scheduler.advanceUntilIdle()
    controller.projectsOpen(threeProjects.take(1), "/work/alpha", loaded = true)
    controller.projectsOpen(threeProjects, "/work/gamma", loaded = true)
    assertEquals(
      listOf("gamma", "beta", "alpha").map { "$it · 127.0.0.1:1" to "/work/$it" },
      controller.rows(),
    )

    // Another connection to the same backend: every row gets the identity it accepted.
    controller.leave()
    controller.connectLink("tcp://127.0.0.1:1#jt=0a1b2c3d&fp=A7FD8A50", openFile = null)
    main.scheduler.advanceUntilIdle()
    val saved = controller.screenState().history
    assertEquals(3, saved.size)
    assertEquals(setOf(joins[1].accepted.encode()), saved.map { it.identity }.toSet())
    assertEquals(
      setOf("tcp://127.0.0.1:1#jt=0a1b2c3d&fp=A7FD8A50"),
      saved.map { it.lastLink }.toSet(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * A row shows its own project once the backend lists it. One that isn't open is opened by the
   * backend first. When that fails, the project that is open stays and a message says so.
   */
  @Test
  fun aRowShowsItsProject() = acceptingEveryLink { controller, joins ->
    controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
    main.scheduler.advanceUntilIdle()
    controller.projectsOpen(threeProjects, "/work/alpha", loaded = true)
    val beta = controller.screenState().history.first { it.project == "/work/beta" }
    controller.leave()

    controller.actions.openSaved(beta)
    main.scheduler.advanceUntilIdle()
    controller.projectsOpen(threeProjects.take(1), "/work/alpha", loaded = false)
    assertSame(joins[1].session, controller.session)
    controller.projectsOpen(threeProjects, "/work/alpha", loaded = false)
    assertEquals("/work/beta", controller.projectPath(assertNotNull(controller.session)))
    assertEquals(emptyList(), controller.closedProjects)
    controller.leave()

    val asked = mutableListOf<String>()
    var opens = true
    controller.openOnBackend = { _, hostPath, onResult ->
      asked += hostPath
      onResult(opens)
    }
    controller.actions.openSaved(beta)
    main.scheduler.runCurrent()
    repeat(2) { controller.projectsOpen(threeProjects.take(1), "/work/alpha", loaded = true) }
    main.scheduler.runCurrent()
    assertEquals(listOf("/work/beta"), asked, "asked once")
    assertEquals(emptyList(), controller.closedProjects)
    controller.projectsOpen(threeProjects, "/work/alpha", loaded = true)
    assertEquals("/work/beta", controller.projectPath(assertNotNull(controller.session)))
    main.scheduler.advanceUntilIdle()
    assertEquals(emptyList(), controller.closedProjects)
    controller.leave()

    opens = false
    controller.actions.openSaved(beta)
    main.scheduler.advanceUntilIdle()
    controller.projectsOpen(threeProjects.take(1), "/work/alpha", loaded = true)
    main.scheduler.advanceUntilIdle()
    assertSame(joins[3].session, controller.session)
    assertEquals(
      "beta couldn't be opened in this IDE Backend.",
      controller.closedProjects.single().text,
    )
    assertTrue(controller.rows().any { it.second == "/work/beta" }, "the row stays")
  }

  private class Join(
    val identity: ClientCertificate?,
    val accepted: ClientCertificate,
    val session: ClientSession,
  )

  private val main = StandardTestDispatcher()

  /** Runs [test] with a controller whose links are all accepted at once, and what each one used. */
  private fun acceptingEveryLink(test: (ConnectController, List<Join>) -> Unit) {
    Dispatchers.setMain(main)
    val controller = testConnectController()
    val joins = mutableListOf<Join>()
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
        val certificate = identity ?: ClientCertificate.create(link, "test")
        joins += Join(identity, certificate, session)
        onAccepted(certificate)
        session
      }
    try {
      test(controller, joins)
    } finally {
      controller.close()
      Dispatchers.resetMain()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/457
   *
   * The backend's DECLINED reads as JetBrains Client's window: "Remote Development", "Connection
   * Declined by Host: User Declined".
   */
  @Test
  fun aDeclinedJoinReadsAsTheClients() {
    val message =
      joinFailedMessage(
        "java.lang.IllegalStateException: Backend refused the connection: DECLINED",
      )
    assertEquals("Remote Development", message.title)
    assertEquals("Connection Declined by Host: User Declined", message.text)
  }
}
