package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.OpenProject
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** New Project and Clone Repository on Android's This device page, and Termux without a project. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class NewProjectInTermuxTest {
  private val alpha = "${Termux.HOME}/work/alpha"

  /** `intellij-backend` as the page sees it: its answers and what it was asked to do. */
  private inner class Script(
    private val help: Result<Termux.Result> = answer(NEW_HELP, exitCode = 2),
    override val hasPermission: Boolean = true,
  ) : Termux {
    /** Null: not running. */
    var projects: List<String>? = null
    var otherClient = false
    /** `start` only answers when the test calls [started]. */
    var startWaits = false
    var started: () -> Unit = {}
    /** Everything but `status`, e.g. `start` or `start /work/alpha`. */
    val asked = mutableListOf<String>()

    override val isInstalled = true

    override fun requestPermission() = error("Not expected")

    override fun run(arguments: List<String>, onResult: (Result<Termux.Result>) -> Unit) {
      if (arguments != listOf("status", "--json")) asked += arguments.joinToString(" ")
      when (arguments.first()) {
        "help" -> onResult(help)
        "status" -> onResult(answer(projects?.let(::running) ?: """{"running":false}"""))
        "stop" -> {
          projects = null
          onResult(answer(""))
        }
        "start" -> {
          val finish = {
            projects = projects.orEmpty() + arguments.drop(1)
            onResult(answer(LINK))
          }
          if (startWaits) started = finish else finish()
        }
        else -> error("Not expected: $arguments")
      }
    }

    private fun running(open: List<String>) =
      """{"running":true,"project":null,"port":5990,"joinLink":"$LINK",""" +
        """"controllerConnected":$otherClient,"projects":[""" +
        open.joinToString { """{"projectPath":"$it"}""" } +
        "]}"

    override fun listFolders(path: String, onResult: (Result<List<Termux.Folder>>) -> Unit) =
      error("Not expected")

    override fun readDetails(
      paths: List<String>,
      onResult: (Result<Map<String, ProjectDetails>>) -> Unit,
    ) = Unit
  }

  private class Join(val project: String?, val isResumed: Boolean)

  private inner class Page(val controller: ConnectController) {
    val joins = CopyOnWriteArrayList<Join>()
    /** The first actions that were run. */
    val ran = CopyOnWriteArrayList<String>()

    /** The backend declines a client that comes back with its old identity. */
    @Volatile var declinesOldIdentity = false

    fun <T> on(action: ConnectController.() -> T): T =
      runBlocking(Dispatchers.Main) { controller.action() }

    fun state() = on { screenState() }

    fun waitUntil(condition: () -> Boolean) {
      val deadline = System.currentTimeMillis() + 5_000
      while (!condition()) {
        check(System.currentTimeMillis() < deadline) { "Not in 5 s; joins ${joins.size}, ran $ran" }
        Thread.sleep(10)
      }
    }
  }

  private fun withPage(script: Script, check: Page.() -> Unit) {
    Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
    // One for each join: leaving ends its connection.
    val backends = CopyOnWriteArrayList<FakeBackend>()
    val controller = testConnectController(termux = script)
    try {
      val nothingListens = ServerSocket(0).use { it.localPort }
      val page = Page(controller)
      controller.newSession = { link, openFile, identity, editors, project, _, _, onAccepted ->
        page.joins += Join(project, identity != null)
        if (identity != null && page.declinesOldIdentity)
          ClientSession(link.copy(port = nothingListens), openFile, identity, editors, project)
        else {
          onAccepted(ClientCertificate.create(link, "test"))
          val backend = FakeBackend().also(backends::add)
          backend.backend { it.addSolution(1, "/work/demo").isLoaded.set(true) }
          backend.settle()
          backend.session("/work/demo")
        }
      }
      controller.runFirstAction = { _, action -> page.ran += action }
      page.on { refresh() }
      page.check()
    } finally {
      runBlocking(Dispatchers.Main) { controller.close() }
      backends.forEach(FakeBackend::close)
      Dispatchers.resetMain()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * Both forms of the help text, which the script prints as an error with exit code 2.
   */
  @Test
  fun theHelpTextTellsWhetherAProjectIsNeeded() {
    fun startsWithoutProject(help: String) = Termux.startsWithoutProject(Termux.Result(2, "", help))
    assertTrue(startsWithoutProject(NEW_HELP))
    assertFalse(startsWithoutProject(OLD_HELP))
    assertFalse(startsWithoutProject("bash: intellij-backend: No such file or directory"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * An older script, one that can't be run and a missing permission leave the page with Open, and
   * nothing is said about it.
   */
  @Test
  fun onlyAScriptThatCanGetsTheButtons() {
    val scripts =
      mapOf(
        Script() to true,
        Script(answer(OLD_HELP, exitCode = 2)) to false,
        Script(Result.failure(IllegalStateException("no answer"))) to false,
        Script(hasPermission = false) to false,
      )
    for ((script, expected) in scripts) withPage(script) {
      assertEquals(expected, state().startsWithoutProject)
      assertNull(state().message)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * The desktop's three buttons, 6 apart. Neither they nor the title are cut off on a phone,
   * upright or sideways, where the connections take a part of the width; only Open without them.
   */
  @Test
  fun theButtonsFitAPhone() {
    val asked = mutableListOf<String>()
    val actions = testConnectActions(runWithoutProject = { asked += it })
    val state = idleConnectState.copy(page = ConnectPage.PHONE, termux = TermuxAccess.READY)
    fun page(startsWithoutProject: Boolean, width: Int, check: ComposeUiTest.() -> Unit) =
      showUi(
        width,
        600,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Column {
              PhonePage(
                state.copy(startsWithoutProject = startsWithoutProject),
                actions,
                ConnectStyles(testFonts, twoLineRows = width == 360),
                onOpen = { asked += "open" },
              )
            }
          }
        },
        check,
      )
    val names = listOf("New Project", "Open", "Clone Repository")
    // Upright; sideways beside the connections, 800 dp and 900 dp wide in all; the tablet's width.
    for (width in listOf(360, 575, 675, 1100)) page(startsWithoutProject = true, width) {
      asked.clear()
      names.forEach { onNodeWithText(it).performClick() }
      assertEquals(listOf("NewProject", "open", "Vcs.VcsClone"), asked)
      val buttons = names.map { onNodeWithText(it).getUnclippedBoundsInRoot() }
      buttons.zipWithNext { left, right -> assertTrue(right.left - left.right >= 6.dp) }
      for (text in names + "Recent Termux Projects") {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(
          SemanticsActions.GetTextLayoutResult,
        ) {
          it(layouts)
        }
        assertFalse(layouts.single().isLineEllipsized(0), "$text is cut off at $width")
      }
      assertEquals(1, buttons.map { it.bottom - it.top }.distinct().size, "no text is wrapped")
    }
    page(startsWithoutProject = false, 360) {
      onNodeWithText("Open").assertExists()
      onAllNodesWithText("New Project").assertCountEquals(0)
      onAllNodesWithText("Clone Repository").assertCountEquals(0)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * Nothing runs: a backend is started without a project and joined, the action runs once, and the
   * history gets no row called "null".
   */
  @Test
  fun aBackendIsStartedWithoutAProject() {
    val script = Script()
    withPage(script) {
      on { actions.runWithoutProject("NewProject") }
      waitUntil { ran.isNotEmpty() }
      assertEquals(listOf("help", "start"), script.asked)
      assertEquals(listOf<String?>(null), joins.map { it.project })
      assertEquals(listOf("NewProject"), ran)
      assertEquals(emptyList(), state().history)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * The backend that runs is used, with the project it has open or without one.
   */
  @Test
  fun theRunningBackendIsUsed() {
    for (open in listOf(emptyList(), listOf(alpha))) {
      val script = Script().apply { projects = open }
      withPage(script) {
        on { actions.runWithoutProject("Vcs.VcsClone") }
        waitUntil { ran.isNotEmpty() }
        assertEquals(listOf("help"), script.asked)
        assertEquals(listOf(open.firstOrNull()), joins.map { it.project })
        assertEquals(listOf("Vcs.VcsClone"), ran)
        assertEquals(open, state().history.map { it.project })
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * Another client is asked about by what the backend has open, and the action still runs after.
   */
  @Test
  fun takeOverNamesWhatItTakes() {
    for ((open, words) in
      listOf(emptyList<String>() to "has no project open", listOf(alpha) to "has alpha open")) {
      val script =
        Script().apply {
          projects = open
          otherClient = true
        }
      withPage(script) {
        on { actions.runWithoutProject("NewProject") }
        val question = assertNotNull(state().question)
        assertContains(question.text, words)
        assertFalse("null" in question.text)
        assertEquals(0, joins.size)
        on { actions.answerQuestion() }
        waitUntil { ran.isNotEmpty() }
        assertEquals(listOf("NewProject"), ran)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * The backend declines our old identity, so we join as a new client: the action isn't lost.
   */
  @Test
  fun theActionSurvivesADeclinedIdentity() {
    val script = Script().apply { projects = listOf(alpha) }
    withPage(script) {
      on { actions.openDiscovered(screenState().discovered.single()) }
      waitUntil { state().history.isNotEmpty() }
      on { leave() }
      declinesOldIdentity = true
      on { actions.runWithoutProject("NewProject") }
      waitUntil { ran.isNotEmpty() }
      assertEquals(listOf(false, true, false), joins.map { it.isResumed })
      assertEquals(listOf("NewProject"), ran)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * Cancel while a backend without a project starts stops it. "No project" was the same as "nothing
   * is starting" before, so a second start went out and the late answer was joined.
   */
  @Test
  fun cancelStopsAStartWithoutAProject() {
    val script = Script().apply { startWaits = true }
    withPage(script) {
      on { actions.runWithoutProject("NewProject") }
      assertEquals(true, state().opening?.cancellable)
      on { actions.runWithoutProject("NewProject") }
      on { actions.cancelStart() }
      on { script.started() }
      assertEquals(listOf("help", "start", "stop"), script.asked)
      assertEquals(0, joins.size)
      assertNull(state().opening)
      assertNull(state().stopping)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * A backend nobody has joined has the desktop's Home row: a tap joins it, Stop ends it and the
   * row goes. The Home project is hidden once it doesn't run.
   */
  @Test
  fun aBackendNobodyJoinedCanBeStopped() {
    val script = Script().apply { projects = emptyList() }
    withPage(script) {
      fun rows() = termuxProjectItems(state(), "", controller.actions)
      val row = rows().single()
      assertEquals("IntelliJ IDEA Home" to true, row.name to row.running)
      on { row.onOpen() }
      waitUntil { joins.isNotEmpty() }
      assertNull(joins.single().project)
      on { assertNotNull(row.onStop)() }
      assertEquals(listOf("help", "stop"), script.asked)
      assertEquals(emptyList(), rows())
    }
    val home = "${Termux.HOME}/IdeaProjects/IdeaHome"
    val saved =
      SavedConnection(ConnectionKind.TERMUX, "", "127.0.0.1", 5990, home, "", "", "", null, 1000)
    val state =
      idleConnectState.copy(
        history = listOf(saved),
        termuxDetails = mapOf(home to ProjectDetails(name = "IntelliJ IDEA Home")),
      )
    assertEquals(emptyList(), termuxProjectItems(state, "", testConnectActions()))
    val running = state.copy(discovered = listOf(DiscoveredBackend("", 5990, home, LINK)))
    assertEquals(
      listOf("IntelliJ IDEA Home"),
      termuxProjectItems(running, "", testConnectActions()).map { it.name },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1106
   *
   * A project made with New Project, or opened inside the session, has a row once its backend is
   * stopped, and only one. It was gone from the list.
   */
  @Test
  fun aProjectOpenedInTheSessionKeepsItsRow() {
    val old = "${Termux.HOME}/work/old"
    val made = "${Termux.HOME}/work/made"
    fun open(vararg paths: String) = paths.map { OpenProject(it.substringAfterLast('/'), it) }
    withPage(Script()) {
      fun rows() = on { screenState().history.map { it.kind to it.project } }
      on { actions.runWithoutProject("NewProject") }
      waitUntil { ran.isNotEmpty() }
      assertEquals(emptyList(), rows())
      on { projectsOpen(open(made), made, loaded = true) }
      on { projectsOpen(open(made, old), made, loaded = true) }
      on { projectsOpen(open(made, old), old, loaded = true) }
      assertEquals(listOf(old, made).map { ConnectionKind.TERMUX to it }, rows())
      on { leave() }
      on { actions.stopTermux() }
      waitUntil { state().discovered.isEmpty() }
      assertEquals(
        listOf("old" to false, "made" to false),
        termuxProjectItems(state(), "", controller.actions).map { it.name to it.running },
      )
    }
  }

  private companion object {
    const val LINK = "tcp://127.0.0.1:5990#jt=token&fp=AB"
    const val NEW_HELP =
      "  intellij-backend start [<project>] [--lan] [--port N] start (or find) the backend\n"
    const val OLD_HELP =
      "  intellij-backend start <project> [--lan] [--port N]   start (or find) the backend\n"

    /** The script prints its help as an error. */
    fun answer(text: String, exitCode: Int = 0) =
      Result.success(
        Termux.Result(
          exitCode,
          text.takeIf { exitCode == 0 }.orEmpty(),
          text.takeIf { exitCode != 0 }.orEmpty(),
        ),
      )
  }
}
