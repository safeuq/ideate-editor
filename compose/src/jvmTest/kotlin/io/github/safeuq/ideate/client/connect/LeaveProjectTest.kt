package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.onNodeWithText
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ExitAnswer
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.stopOrKeepRunningQuestion
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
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

/**
 * Leaving a project by Android's Back, the editor window's close button or Close Project: the
 * backend's question, and "Disconnected. The backend keeps running…" only when it does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LeaveProjectTest {
  private val main = StandardTestDispatcher()
  private val fakeBackend = FakeBackend()
  private val fired = CopyOnWriteArrayList<String>()
  private val choices = MemoryText()
  private val controller by lazy { testConnectController() }

  @BeforeTest fun setMain() = Dispatchers.setMain(main)

  @AfterTest
  fun closeAll() {
    controller.close()
    fakeBackend.close()
    Dispatchers.resetMain()
  }

  /** The project /work/alpha, shown; [question]: the backend asks "Stop … or Keep It Running". */
  private fun open(question: Boolean = true, key: String = "DefaultGatewayExitMsg"): ClientSession {
    fakeBackend.backend { protocol ->
      val solution = protocol.addSolution(1, "/work/alpha")
      if (question) protocol.stopOrKeepRunningQuestion(solution, fired, key = key)
    }
    fakeBackend.settle()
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
          sharedConnection = fakeBackend.connection,
          exitChoices = choices,
        )
      }
    controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
    settle()
    val session = assertNotNull(controller.session)
    val deadline = System.nanoTime() + 5_000_000_000
    while (session.state.value.project.openProjects.isEmpty() && System.nanoTime() < deadline) {
      Thread.sleep(10)
      settle()
    }
    return session
  }

  private fun settle() {
    fakeBackend.settle()
    // Not advanceUntilIdle: it never ends while a Compose test draws on this clock.
    main.scheduler.runCurrent()
  }

  private fun ClientSession.answer(answer: ExitAnswer, doNotAsk: Boolean = false) {
    assertNotNull(state.value.exitQuestion)
    answerExit(answer, doNotAsk)
    settle()
  }

  private fun shownMessage() = controller.screenState().message?.text

  private val keepsRunning = IdeateBundle.message("connect.disconnected")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * Android's Back asks the backend's question, as the desktop's close button; it left without a
   * word. Cancel keeps the project, and the next Back asks again.
   */
  @Test
  fun backAsksAndCancelStays() {
    val session = open()
    val handlers = mutableListOf<() -> Unit>()
    showUi(
      1200,
      800,
      {
        CompositionLocalProvider(
          LocalBackHandler provides
            { enabled, onBack ->
              SideEffect { if (enabled) handlers += onBack }
            },
        ) {
          EditorApp(controller, session, testFonts)
        }
      },
    ) {
      repeat(2) {
        handlers.last()()
        settle()
        session.answer(ExitAnswer.CANCEL)
        assertSame(session, controller.session)
        assertNull(shownMessage())
      }
      assertEquals(listOf("exitCall", "exitCall"), fired)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/588
   *
   * The screen stays as it was while the connection is lost, but not the Breakpoints window: it
   * would lie over the message.
   */
  @Test
  fun theBreakpointsWindowClosesWithTheConnection() {
    val session = open()
    val title = IdeateBundle.message("breakpoints.dialog.title")
    showUi(1200, 800, { EditorApp(controller, session, testFonts) }) {
      session.viewBreakpoints()
      settle()
      waitForIdle()
      onNodeWithText(title).assertExists()
      fakeBackend.connection.connectionLost(IOException("gone")) {}
      settle()
      waitForIdle()
      assertNotNull(session.state.value.connectionState.connectionLost)
      onNodeWithText(title).assertDoesNotExist()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * The message says that the backend keeps running; after "Close and Stop" it doesn't.
   */
  @Test
  fun noMessageAfterCloseAndStop() {
    val session = open()
    controller.closeEditorWindow()
    settle()
    session.answer(ExitAnswer.PRIMARY)
    assertNull(controller.session)
    assertNull(shownMessage())
    assertEquals(listOf("exitCall", "primary"), fired)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/629 */
  @Test
  fun theMessageAfterCloseAndKeepRunning() {
    val session = open()
    controller.closeEditorWindow()
    settle()
    session.answer(ExitAnswer.SECONDARY)
    assertNull(controller.session)
    assertEquals(keepsRunning, shownMessage())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * Close Project ends the session through [EditorApp], which then leaves.
   */
  @Test
  fun closeProjectTellsTheAnswerToo() {
    for ((answer, message) in
      listOf(ExitAnswer.PRIMARY to null, ExitAnswer.SECONDARY to keepsRunning)) {
      val session = if (controller.session == null && fired.isEmpty()) open() else reopen()
      session.closeProject("/work/alpha")
      settle()
      session.answer(answer)
      assertTrue(session.state.value.exited)
      controller.leave()
      assertEquals(message, shownMessage(), "after $answer")
    }
  }

  /** The same backend joined once more. */
  private fun reopen(): ClientSession {
    controller.connectLink("tcp://127.0.0.1:1#jt=e29d662f&fp=A7FD8A50", openFile = null)
    settle()
    val session = assertNotNull(controller.session)
    while (session.state.value.project.openProjects.isEmpty()) {
      Thread.sleep(10)
      settle()
    }
    return session
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * "Don't ask again" keeps the answer: nothing is asked, and the message follows that answer.
   */
  @Test
  fun aKeptAnswerDecidesTheMessage() {
    choices.text = "UNATTHSTCLNT_ON_CLOSEDefaultGatewayExitMsg=0"
    open()
    controller.closeEditorWindow()
    settle()
    assertNull(controller.session)
    assertNull(shownMessage())

    choices.text = "UNATTHSTCLNT_ON_CLOSEDefaultGatewayExitMsg=1"
    reopen()
    controller.closeEditorWindow()
    settle()
    assertNull(controller.session)
    assertEquals(keepsRunning, shownMessage())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * Another question's first answer need not stop the backend, and without a question nothing does.
   */
  @Test
  fun anotherQuestionKeepsTheBackendRunning() {
    val session = open(key = "SomeoneElsesMsg")
    controller.closeEditorWindow()
    settle()
    session.answer(ExitAnswer.PRIMARY)
    assertEquals(keepsRunning, shownMessage())
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/629 */
  @Test
  fun withoutAQuestionTheMessageStays() {
    open(question = false)
    controller.closeEditorWindow()
    settle()
    assertNull(controller.session)
    assertEquals(keepsRunning, shownMessage())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * With the connection down there is nobody to ask: it leaves at once, and the backend runs on.
   */
  @Test
  fun aLostConnectionLeavesWithTheMessage() {
    open()
    fakeBackend.connectionDown(true)
    controller.closeEditorWindow()
    settle()
    assertNull(controller.session)
    assertEquals(keepsRunning, shownMessage())
    assertEquals(emptyList(), fired)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * Two quick Backs ask once, also while the terminals are still being checked, and don't leave
   * past the question. With a kept answer they leave once: the second would bring the message back.
   */
  @Test
  fun twoQuickBacksAskOnce() {
    val slowCheck = {
      Thread.sleep(200)
      emptyList<String>()
    }
    val session = open()
    session.runningTerminalsForTest = slowCheck
    repeat(2) { controller.closeEditorWindow() }
    val deadline = System.nanoTime() + 5_000_000_000
    while (session.state.value.exitQuestion == null && System.nanoTime() < deadline) {
      Thread.sleep(10)
    }
    Thread.sleep(300)
    settle()
    assertSame(session, controller.session)
    assertEquals(listOf("exitCall"), fired)
    session.answer(ExitAnswer.PRIMARY)

    choices.text = "UNATTHSTCLNT_ON_CLOSEDefaultGatewayExitMsg=0"
    reopen().runningTerminalsForTest = slowCheck
    fired.clear()
    repeat(2) { controller.closeEditorWindow() }
    Thread.sleep(600)
    settle()
    assertNull(controller.session)
    assertNull(shownMessage())
    assertEquals(listOf("exitCall", "primary"), fired)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * A check of the terminals that fails must not make every later Back do nothing.
   */
  @Test
  fun aFailedTerminalCheckCanBeTriedAgain() {
    val session = open()
    session.runningTerminalsForTest = { error("no ps") }
    controller.closeEditorWindow()
    Thread.sleep(200)
    settle()
    session.runningTerminalsForTest = null
    controller.closeEditorWindow()
    settle()
    assertNotNull(session.state.value.exitQuestion)
  }
}
