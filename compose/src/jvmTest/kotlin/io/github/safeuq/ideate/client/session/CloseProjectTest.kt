package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.kernel.DebugApis
import io.github.safeuq.ideate.client.kernel.DebuggerJsonApi
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.closeProjectsWhenAsked
import io.github.safeuq.ideate.client.testing.recordActionCalls
import io.github.safeuq.ideate.client.testing.stopOrKeepRunningQuestion
import io.github.safeuq.ideate.client.ui.MenuItem
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull

/** File | Close Project, a project tab's close button and Search Everywhere's row. */
class CloseProjectTest {
  private val fakeBackend = FakeBackend()
  private val closed = CopyOnWriteArrayList<RdProjectId>()
  private val fired = CopyOnWriteArrayList<String>()
  private val actionCalls = CopyOnWriteArrayList<RdCallActionRequest>()
  private var cancelled = false

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun open(vararg hostPaths: String, exitSilently: Boolean = false) {
    fakeBackend.backend { protocol ->
      protocol.closeProjectsWhenAsked(closed) { cancelled }
      protocol.recordActionCalls(actionCalls)
      hostPaths.forEachIndexed { index, hostPath ->
        val solution = protocol.addSolution(index + 1, hostPath)
        protocol.stopOrKeepRunningQuestion(solution, fired, exitSilently)
      }
    }
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * With another project open, closing one asks nothing here; the backend removes it and its tab
   * goes.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/543
   *
   * The backend's own CloseProject action runs, for that project: it asks about running programs.
   */
  @Test
  fun closingOneOfTwoProjectsTellsTheBackend() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }

    session.closeProject("/work/beta")
    fakeBackend.settle()

    assertEquals(listOf(RdProjectId("p-beta")), closed)
    assertEquals(listOf("CloseProject"), actionCalls.map { it.actionId })
    assertEquals(emptyList(), fired)
    assertEquals(
      listOf("/work/alpha"),
      session.state.value.project.openProjects.map { it.hostPath },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/588
   *
   * The Breakpoints window goes with its project
   * (`BreakpointsDialogFactory.projectClosingBeforeSave`); another project's closing leaves it.
   */
  @Test
  fun theBreakpointsWindowGoesWithItsProject() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.viewBreakpoints()

    session.closeProject("/work/beta")
    fakeBackend.settle()
    assertTrue(session.state.value.breakpoints.breakpointsDialog.open)

    // Closing the last one would ask a question first.
    fakeBackend.backend { it.addSolution(3, "/work/gamma") }
    fakeBackend.settle()
    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertFalse(session.state.value.breakpoints.breakpointsDialog.open)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/543
   *
   * Cancel in the backend's question about a running program keeps the project, and it can be
   * closed later.
   */
  @Test
  fun cancelInTheBackendsQuestionKeepsTheProject() {
    cancelled = true
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }

    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertEquals(
      listOf("/work/alpha", "/work/beta"),
      session.state.value.project.openProjects.map { it.hostPath },
    )
    assertFalse(session.state.value.exited)

    cancelled = false
    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertEquals(listOf(RdProjectId("p-alpha")), closed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * Closing the last project asks the backend's question, as
   * `UnattendedHostClientApplicationListener.askUserAboutClosing`: `exitCall` first, nothing
   * closed; the answer fires its action and the session ends.
   */
  @Test
  fun closingTheLastProjectAsksTheBackendsQuestion() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }

    session.closeProject("/work/alpha")
    fakeBackend.settle()
    val question = assertNotNull(session.state.value.exitQuestion)
    assertEquals("Stop the IDE Backend or Keep It Running", question.title)
    assertEquals("Close and Stop", question.primary)
    assertEquals("Close and Keep Running", question.secondary)
    assertNull(question.third)
    assertEquals(listOf("exitCall"), fired)
    assertEquals(emptyList(), closed)

    session.answerExit(ExitAnswer.SECONDARY, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(listOf("exitCall", "secondary"), fired)
    assertNull(session.state.value.exitQuestion)
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/516
   *
   * While the connection is down nobody can answer the question, so leaving and quitting work at
   * once.
   */
  @Test
  fun withoutAConnectionNothingIsAsked() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    fakeBackend.connectionDown(true)
    var quit = false
    session.exitApplication { quit = true }
    fakeBackend.settle()
    assertTrue(quit)
    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertNull(session.state.value.exitQuestion)
    assertEquals(emptyList(), fired)
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/491
   *
   * The backend's text names the JetBrains Client; here it is Ideate that closes. The rest of the
   * text stays as the backend sent it.
   */
  @Test
  fun theQuestionNamesIdeate() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertEquals(
      "You are about to close Ideate. Do you also want to stop the IDE backend or keep it " +
        "running on the host?",
      session.state.value.exitQuestion?.text,
    )
    assertEquals("Close this window?", withOwnName("Close this window?"))
    assertEquals("Ideate is closing", withOwnName("JetBrains Client is closing"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * Cancel sends nothing more and keeps the project.
   */
  @Test
  fun cancelKeepsTheProject() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.closeProject("/work/alpha")
    fakeBackend.settle()

    session.answerExit(ExitAnswer.CANCEL, doNotAsk = true)
    fakeBackend.settle()

    assertEquals(listOf("exitCall"), fired)
    assertNull(session.state.value.exitQuestion)
    assertFalse(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * "Don't ask again" keeps the answer under the client's key; the next time nothing is asked and
   * that answer is sent.
   */
  @Test
  fun aKeptAnswerIsSentWithoutAsking() {
    open("/work/alpha")
    val choices = MemoryText()
    val first = fakeBackend.session("/work/alpha", exitChoices = choices)
    fakeBackend.settle()
    first.closeProject("/work/alpha")
    fakeBackend.settle()
    first.answerExit(ExitAnswer.PRIMARY, doNotAsk = true)
    fakeBackend.settle()
    assertEquals("UNATTHSTCLNT_ON_CLOSEDefaultGatewayExitMsg=0", choices.text)

    fired.clear()
    val second = fakeBackend.session("/work/alpha", exitChoices = choices)
    fakeBackend.settle()
    second.closeProject("/work/alpha")
    fakeBackend.settle()
    assertNull(second.state.value.exitQuestion)
    assertEquals(listOf("exitCall", "primary"), fired)
    assertTrue(second.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * `exitSilently`: no question, the primary action.
   */
  @Test
  fun aSilentExitAsksNothing() {
    open("/work/alpha", exitSilently = true)
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertNull(session.state.value.exitQuestion)
    assertEquals(listOf("exitCall", "primary"), fired)
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * Quitting the app with two projects open asks the backend's question once, and quits only after
   * the answer was sent; it quit without telling the backend.
   */
  @Test
  fun quittingAsksOnceAndTellsTheBackend() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.exitApplication { fired += "quit" }
    fakeBackend.settle()
    assertNotNull(session.state.value.exitQuestion)
    assertEquals(listOf("exitCall"), fired)

    session.answerExit(ExitAnswer.SECONDARY, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(setOf("exitCall", "secondary", "quit"), fired.toSet())
    assertEquals(3, fired.size)
    assertNull(session.state.value.exitQuestion)
    assertEquals(emptyList(), closed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * Cancel keeps the app, and a later Close Project ends the session only, not the app.
   */
  @Test
  fun cancelStopsTheQuit() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.exitApplication { fired += "quit" }
    fakeBackend.settle()
    session.answerExit(ExitAnswer.CANCEL, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(listOf("exitCall"), fired)
    assertFalse(session.state.value.exited)

    session.closeProject("/work/alpha")
    fakeBackend.settle()
    session.answerExit(ExitAnswer.SECONDARY, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(listOf("exitCall", "exitCall", "secondary"), fired)
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/629
   *
   * Quitting the app right after the question was answered for the window: it quits, and the
   * backend isn't told twice.
   */
  @Test
  fun quittingAfterTheAnswerAsksNothing() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.exitApplication {}
    fakeBackend.settle()
    session.answerExit(ExitAnswer.PRIMARY, doNotAsk = false)
    var quit = false
    session.exitApplication { quit = true }
    fakeBackend.settle()
    assertTrue(quit)
    assertEquals(listOf("exitCall", "primary"), fired)
    assertTrue(session.stopsBackend)
  }

  private fun sessionWithRunningTerminals(vararg titles: String) =
    fakeBackend.session("/work/alpha").also {
      it.runningTerminalsForTest = { titles.toList() }
      fakeBackend.settle()
    }

  /** The terminals are checked on a thread of their own. */
  private fun ClientSession.waitForTerminateQuestion() {
    val deadline = System.nanoTime() + 5_000_000_000
    while (state.value.terminateQuestions.isEmpty() && System.nanoTime() < deadline) Thread.sleep(
      10,
    )
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * As `TerminalProcessesClosingNotifier`: closing the project asks once for all terminals with
   * running processes, before the backend's question; it closed them without a word.
   */
  @Test
  fun runningTerminalsAreAskedAboutBeforeTheProjectCloses() {
    open("/work/alpha")
    val session = sessionWithRunningTerminals("Local", "sleep")
    session.closeProject("/work/alpha")
    session.waitForTerminateQuestion()
    val question = session.state.value.terminateQuestions.single()
    assertEquals(listOf("Local", "sleep"), question.titles)
    assertNull(session.state.value.exitQuestion)
    assertEquals(emptyList(), fired)

    session.answerTerminate(question, terminate = true, doNotAsk = false)
    fakeBackend.settle()
    assertEquals(emptyList(), session.state.value.terminateQuestions)
    assertNotNull(session.state.value.exitQuestion)

    // The backend's question is cancelled and the project closed again: the yes still holds.
    session.answerExit(ExitAnswer.CANCEL, doNotAsk = false)
    session.closeProject("/work/alpha")
    fakeBackend.settle()
    assertEquals(emptyList(), session.state.value.terminateQuestions)
    assertNotNull(session.state.value.exitQuestion)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/492 */
  @Test
  fun cancelForTheTerminalsKeepsTheApp() {
    open("/work/alpha")
    val session = sessionWithRunningTerminals("Local")
    var quit = false
    session.exitApplication { quit = true }
    session.waitForTerminateQuestion()
    session.answerTerminate(
      session.state.value.terminateQuestions.single(),
      terminate = false,
      doNotAsk = false,
    )
    fakeBackend.settle()
    assertFalse(quit)
    assertNull(session.state.value.exitQuestion)
    assertFalse(session.state.value.exited)

    // Closing the project later leaves; it must not quit.
    session.closeProject("/work/alpha")
    session.waitForTerminateQuestion()
    session.answerTerminate(
      session.state.value.terminateQuestions.single(),
      terminate = true,
      doNotAsk = false,
    )
    session.answerExit(ExitAnswer.SECONDARY, doNotAsk = false)
    fakeBackend.settle()
    assertFalse(quit)
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Another project's tab closes: the terminals are the shown project's and stay.
   */
  @Test
  fun anotherProjectClosesWithoutTheQuestion() {
    open("/work/alpha", "/work/beta")
    val session = sessionWithRunningTerminals("Local")
    session.closeProject("/work/beta")
    fakeBackend.settle()
    assertEquals(listOf(RdProjectId("p-beta")), closed)
    assertEquals(emptyList(), session.state.value.terminateQuestions)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Without a connection the terminals are still asked about, the backend's question isn't.
   */
  @Test
  fun runningTerminalsAreAskedAboutWithoutAConnection() {
    open("/work/alpha")
    val session = sessionWithRunningTerminals("Local")
    fakeBackend.connectionDown(true)
    var quit = false
    session.exitApplication { quit = true }
    session.waitForTerminateQuestion()
    assertFalse(quit)
    session.answerTerminate(
      session.state.value.terminateQuestions.single(),
      terminate = true,
      doNotAsk = false,
    )
    fakeBackend.settle()
    assertTrue(quit)
    assertEquals(emptyList(), fired)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/539
   *
   * Close Project, which the client runs, was missing on Search Everywhere's Actions tab, as a row
   * that isn't supported. Without a connection the tab stayed empty: it waited for the backend.
   */
  @Test
  fun closeProjectIsFoundWithAndWithoutAConnection() {
    open("/work/alpha")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    session.actionSearch.clientActionsShown(FRONTEND_ONLY_CLIENT_ACTIONS)
    session.actionSearch.backendRegistered(
      listOf(
        ActionModel(
          PresentationModel(0x3, "Close Project", null, null, null, false),
          emptyList(),
          OwnerAccessRequirementsModel(),
          ActionBehaviourSpecificationModel.BackendOnly,
          false,
          false,
          false,
          "CloseProject",
        ),
      ),
    )
    for (down in listOf(false, true)) {
      fakeBackend.connectionDown(down)
      var found: ActionResults? = null
      session.searchActions("close project", includeDisabled = false, withOptions = true) {
        found = it
      }
      fakeBackend.settle()

      val row = assertNotNull(found, "no answer").rows.single()
      assertEquals("Close Project", row.text)
      assertTrue(row.enabled)
    }
    session.runFoundAction("CloseProject")
    fakeBackend.settle()
    assertTrue(session.state.value.exited)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * Search Everywhere's Close Project row closes the project once, as the menu's row does.
   */
  @Test
  fun searchEverywheresRowClosesAsTheClientDoes() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/beta").also { fakeBackend.settle() }
    session.runFoundAction("CloseProject")
    fakeBackend.settle()
    assertEquals(listOf(RdProjectId("p-beta")), closed)
    assertEquals(1, actionCalls.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/455
   *
   * File | Close Project is enabled and closes the shown project.
   */
  @Test
  fun theMenuRowClosesTheShownProject() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/beta").also { fakeBackend.settle() }
    val item =
      session
        .withClientRows(listOf(fileMenu()))
        .single { it.label == "File" }
        .entries
        .filterIsInstance<MenuItem>()
        .single {
          it.label == "Close Project"
        }
    assertTrue(item.enabled)
    item.onClick()
    session.runFoundAction(checkNotNull(session.state.value.chosenAction))
    fakeBackend.settle()
    assertEquals(listOf(RdProjectId("p-beta")), closed)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/538
   *
   * Run | View Breakpoints…, another row of the client's own, is enabled and runs the action, which
   * opens the Breakpoints dialog.
   */
  @Test
  fun theMenuRowOpensTheBreakpointsDialog() {
    val run =
      io.github.safeuq.ideate.client.ui.SubMenu("Run", listOf(MenuItem("Toggle Breakpoint")))
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/beta").also { fakeBackend.settle() }
    val item =
      session
        .withClientRows(listOf(run))
        .single { it.label == "Run" }
        .entries
        .filterIsInstance<MenuItem>()
        .single {
          it.label == "View Breakpoints…"
        }
    assertTrue(item.enabled)
    item.onClick()
    assertEquals(ClientSession.VIEW_BREAKPOINTS, session.state.value.chosenAction)
  }

  private fun fileMenu() =
    io.github.safeuq.ideate.client.ui.SubMenu(
      "File",
      listOf(MenuItem("Recent Projects")),
      id = ClientSession.FILE_MENU,
    )

  /** What was asked of a program's process, e.g. `destroyProcess "Main"`. */
  private val processCalls = CopyOnWriteArrayList<String>()

  /** [names] run in beta, which has no session of its own here. */
  private fun ClientSession.running(vararg names: String): DebugSessions {
    val listed = names.joinToString {
      """{"id":"$it","sessionDataDto":{"id":1},"processHandlerDto":{"processHandlerId":"$it"}}"""
    }
    val sessions =
      JsonWithFlows(
        Json.parseToJsonElement("""{"list":[$listed],"eventFlow":"events"}"""),
        mapOf("events" to emptyFlow()),
      )
    val none = DebuggerJsonApi { _, _ -> Unit }
    val scope = CoroutineScope(Dispatchers.Unconfined)
    val programs =
      DebugSessions(
        DebugApis(
          manager = DebuggerJsonApi { method, _ -> if (method == "sessions") sessions else Unit },
          session = none,
          stack = none,
          value = none,
          tab = DebuggerJsonApi { _, _ -> emptyFlow<JsonWithFlows>() },
          process = DebuggerJsonApi { method, args -> processCalls += "$method ${args.last()}" },
          evaluator = none,
          modifier = none,
          navigation = none,
          javaActions = none,
          javaSession = none,
          markup = none,
        ),
        JsonNull,
        scope,
        {},
        {},
      )
    scope.launch { programs.follow() }
    programs.state.value = DebugState(names.map { DebugTab("\"$it\"", it) })
    connection.debugSessions["p-beta"] = programs
    return programs
  }

  private fun DebugSessions.ends(name: String) {
    state.update { now ->
      now.copy(tabs = now.tabs.map { if (it.name == name) it.copy(stopped = true) else it })
    }
    fakeBackend.settle()
  }

  /**
   * A project with a debugged program closed without a word, and the program went on until the
   * backend stopped. Now each program is asked about, and the project closes after the last one has
   * ended.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/533
   */
  @Test
  fun aRunningProgramIsAskedAboutBeforeItsProjectCloses() {
    open("/work/alpha", "/work/beta")
    val session = fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
    val programs = session.running("Main", "Server")
    fun question() = session.state.value.project.projectClosing
    fun answer(close: ProcessClose?) {
      session.answerProjectClose(assertNotNull(question()), close, doNotAsk = false)
      fakeBackend.settle()
    }

    session.closeProject("/work/beta")
    fakeBackend.settle()
    assertEquals("Main", question()?.name)
    answer(null)
    assertNull(question())
    assertEquals(emptyList(), processCalls)

    session.closeProject("/work/beta")
    fakeBackend.settle()
    answer(ProcessClose.TERMINATE)
    assertEquals(false, question()?.asks)
    assertEquals(listOf("destroyProcess \"Main\""), processCalls)
    assertEquals(emptyList(), closed)
    programs.ends("Main")
    assertEquals("Server", question()?.name)
    // It ends by itself: the question goes, and the project closes as asked.
    programs.ends("Server")
    assertNull(question())
    assertEquals(listOf(RdProjectId("p-beta")), closed)
  }

  /**
   * "Don't ask again" holds for a closing project too.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/533
   */
  @Test
  fun aKeptAnswerEndsTheProgramAtOnce() {
    open("/work/alpha", "/work/beta")
    val choices = MemoryText().apply { text = "processCloseConfirmation=TERMINATE" }
    val session = fakeBackend.session("/work/alpha", exitChoices = choices)
    fakeBackend.settle()
    val programs = session.running("Main")
    session.closeProject("/work/beta")
    fakeBackend.settle()
    assertEquals(false, session.state.value.project.projectClosing?.asks)
    assertEquals(listOf("destroyProcess \"Main\""), processCalls)
    programs.ends("Main")
    assertEquals(listOf(RdProjectId("p-beta")), closed)
  }
}
