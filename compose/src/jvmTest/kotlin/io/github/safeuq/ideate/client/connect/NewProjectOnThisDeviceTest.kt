package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.ssh.HostProjects
import io.github.safeuq.ideate.client.ssh.HostStatus
import io.github.safeuq.ideate.client.ssh.InstalledIde
import io.github.safeuq.ideate.client.ssh.LaunchFailure
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.ssh.RunningBackend
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemorySecrets
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** New Project and Clone Repository on the This device page, and a backend without a project. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class NewProjectOnThisDeviceTest {
  private val idea = ide("/Applications/IntelliJ IDEA.app/Contents", "IntelliJ IDEA")
  private val pyCharm = ide("/Applications/PyCharm.app/Contents", "PyCharm")
  private val link = "tcp://127.0.0.1:5990#jt=token&fp=AB"

  private fun ide(path: String, name: String) =
    InstalledIde(path, null, "IU", "263.7307.200", "2026.3", name)

  /** What was done to the host, e.g. `launch <idePath> null`. */
  private val done = CopyOnWriteArrayList<String>()
  /** What the page connected to: the project and the first action. */
  private val connected = CopyOnWriteArrayList<Pair<String?, String?>>()

  private inner class Computer(
    private val ides: List<InstalledIde>,
    private val recent: List<RecentProject> = emptyList(),
  ) : RemoteHost by unused() {
    /** The status of each IDE's backend. */
    val backends = java.util.concurrent.ConcurrentHashMap<String, HostStatus>()

    fun run(ide: InstalledIde, pid: Long = 1, vararg projects: HostStatus.Project) {
      backends[ide.idePath] = HostStatus(pid, ide.idePath, true, false, link, projects.toList())
    }

    override fun projectsAndIdes() = HostProjects(recent, ides)

    override fun installedIdes() = ides

    override fun home() = "/Users/me"

    override val origin = null

    override fun status(idePath: String, projectPath: String?) = backends[idePath]

    override fun runningBackends(idePaths: List<String>) = idePaths.mapNotNull { path ->
      backends[path]?.let { RunningBackend(path, it.appPid) }
    }

    override fun launch(idePath: String, projectPath: String?): String {
      done += "launch $idePath $projectPath"
      run(ides.first { it.idePath == idePath })
      return "/logs"
    }

    override fun launchFailure(logsDir: String): LaunchFailure? = null

    override fun stop(idePath: String, projectPath: String?) {
      done += "stop $idePath $projectPath"
      backends.remove(idePath)
    }
  }

  private fun withController(computer: Computer, check: (SshController) -> Unit) {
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
          localHost = { computer },
          projectDetails = { ProjectDetails() },
        ),
        connect = { _, project, _, _, action, _ -> connected += project to action },
      )
    try {
      controller.refresh()
      waitUntil { controller.state.local?.phase == SshHostView.Phase.READY }
      waitUntil {
        val local = controller.state.local
        local?.runningIdes.orEmpty().containsAll(computer.backends.keys)
      }
      check(controller)
    } finally {
      controller.close()
      waitForBackgroundWork()
      Dispatchers.resetMain()
    }
  }

  private fun waitUntil(condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 5_000
    while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
  }

  private fun page(
    width: Int,
    view: SshHostView,
    actions: SshActions = testSshActions,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      width,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column { LocalPage(view, emptyMap(), actions, ConnectStyles(testFonts, false)) }
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * The buttons of IntelliJ's welcome screen, in its order and 6 apart; the title gives way.
   */
  @Test
  fun theButtonsOfTheWelcomeScreen() {
    val asked = mutableListOf<String>()
    val view = SshHostView(localEntry, SshHostView.Phase.READY, home = "/Users/me")
    val actions =
      sshActions(newProjectOn = { asked += "open" }, runWithoutProject = { asked += it })
    for (width in listOf(700, 400)) {
      asked.clear()
      page(width, view, actions) {
        val names = listOf("New Project", "Open", "Clone Repository")
        names.forEach { onNodeWithText(it).performClick() }
        assertEquals(listOf("NewProject", "open", "Vcs.VcsClone"), asked)
        val title = onNodeWithText("Recent Projects").getUnclippedBoundsInRoot()
        val buttons = names.map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertTrue(title.right <= buttons.first().left)
        buttons.zipWithNext { left, right -> assertTrue(right.left - left.right >= 6.dp) }
        assertTrue(buttons.last().right <= width.dp)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * With one IDE nothing is asked: a backend without a project is started, once.
   */
  @Test
  fun withoutABackendOneIsStartedWithoutAProject() =
    withController(Computer(listOf(idea))) { controller ->
      controller.actions.runWithoutProject("NewProject")
      waitUntil { connected.isNotEmpty() }
      assertEquals(listOf<Pair<String?, String?>>(null to "NewProject"), connected)
      assertEquals(listOf("launch ${idea.idePath} null"), done)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * The one IDE that has a backend is used, with whatever project it has open.
   */
  @Test
  fun theRunningBackendIsUsed() {
    val computer = Computer(listOf(idea, pyCharm))
    computer.run(pyCharm, 1, HostStatus.Project("/Users/me/work/alpha", link, false))
    withController(computer) { controller ->
      controller.actions.runWithoutProject("Vcs.VcsClone")
      waitUntil { connected.isNotEmpty() }
      assertEquals(listOf<Pair<String?, String?>>(null to "Vcs.VcsClone"), connected)
      assertEquals(emptyList(), done)
      assertNull(controller.state.dialog)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * With several IDEs and none or two of them running the user chooses; no folder is asked for.
   */
  @Test
  fun withNoneOrTwoRunningTheIdeIsChosen() {
    for (running in listOf(emptyList(), listOf(idea, pyCharm))) {
      connected.clear()
      done.clear()
      val computer = Computer(listOf(idea, pyCharm))
      running.forEach { computer.run(it) }
      withController(computer) { controller ->
        controller.actions.runWithoutProject("NewProject")
        waitUntil { controller.state.dialog != null }
        showUi(
          600,
          600,
          {
            CompositionLocalProvider(LocalClientFonts provides testFonts) {
              SshOverlays(controller.state, controller.actions, testFonts)
            }
          },
        ) {
          onNodeWithText("Choose IDE and Project").assertExists()
          onAllNodesWithText("Project directory", substring = true).assertCountEquals(0)
        }
        assertEquals(emptyList(), connected)
        controller.actions.ideChosen(pyCharm)
        controller.actions.startAndConnect()
        waitUntil { connected.isNotEmpty() }
        assertEquals(listOf<Pair<String?, String?>>(null to "NewProject"), connected)
        val started =
          if (running.isEmpty()) listOf("launch ${pyCharm.idePath} null") else emptyList()
        assertEquals(started, done)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * Another client on any of the backend's projects is asked about first.
   */
  @Test
  fun anotherClientIsAskedAbout() {
    val computer = Computer(listOf(idea))
    computer.run(
      idea,
      1,
      HostStatus.Project("/Users/me/work/alpha", link, false),
      HostStatus.Project("/Users/me/work/beta", link, true),
    )
    withController(computer) { controller ->
      controller.actions.runWithoutProject("NewProject")
      waitUntil { controller.state.question != null }
      assertEquals(emptyList(), connected)
      controller.actions.answerQuestion()
      waitUntil { connected.isNotEmpty() }
      assertEquals(1, connected.size)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * A backend nobody has joined has its row; Stop ends it and the row goes. A backend that took its
   * place in the meantime isn't stopped.
   */
  @Test
  fun aBackendNobodyJoinedCanBeStopped() {
    val computer = Computer(listOf(idea)).apply { run(idea, pid = 7) }
    withController(computer) { controller ->
      fun rows() = recentProjectItems(controller.state.local!!, emptyMap(), "", controller.actions)
      assertEquals(listOf("IntelliJ IDEA Home" to true), rows().map { it.name to it.running })

      val old = rows().single()
      computer.run(idea, pid = 8)
      old.onStop!!()
      waitUntil { controller.state.local?.unlistedBackends?.singleOrNull()?.pid == 8L }
      assertEquals(emptyList(), done)

      rows().single().onStop!!()
      waitUntil { rows().isEmpty() }
      assertEquals(listOf("stop ${idea.idePath} null"), done)
      assertEquals(emptyList(), rows())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * IntelliJ hides its Home project in recent projects; it is there only to be stopped. A project
   * of the user's that is called IdeaHome stays.
   */
  @Test
  fun homeShowsOnlyWhileItRuns() {
    val home = RecentProject("/Users/me/IdeaProjects/IdeaHome", idea.idePath, 2, false)
    val own = RecentProject("/Users/me/work/IdeaHome", idea.idePath, 1, false)
    val details = mapOf(home.projectPath to ProjectDetails(name = "IntelliJ IDEA Home"))
    fun names(running: Boolean, search: String) =
      recentProjectItems(
          SshHostView(
            localEntry,
            SshHostView.Phase.READY,
            projects = listOf(home.copy(running = running), own),
            ides = listOf(idea),
            home = "/Users/me",
          ),
          details,
          search,
          testSshActions,
        )
        .map { it.name }
    for (search in listOf("", "home")) {
      assertEquals(listOf("IdeaHome"), names(running = false, search))
      assertEquals(listOf("IntelliJ IDEA Home", "IdeaHome"), names(running = true, search))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/360
   *
   * The action runs once the project has loaded, and only for the connection it was asked for.
   */
  @Test
  fun theActionRunsOnceTheProjectIsThere() {
    Dispatchers.setMain(Dispatchers.Default.limitedParallelism(1))
    val backend = FakeBackend()
    try {
      backend.backend { it.addSolution(1, "/work/demo").isLoaded.set(true) }
      backend.settle()
      val controller = testConnectController()
      controller.newSession = { joinLink, _, _, _, _, _, _, onAccepted ->
        onAccepted(ClientCertificate.create(joinLink, "test"))
        backend.session("/work/demo")
      }
      val ran = CopyOnWriteArrayList<Pair<Boolean, String>>()
      controller.runFirstAction = { session, action ->
        ran += (session.state.value.project.shownProject != null) to action
      }
      runBlocking(Dispatchers.Main) {
        controller.connectSsh(link, null, THIS_DEVICE, null, "NewProject")
      }
      waitUntil { ran.isNotEmpty() }
      assertEquals(listOf(true to "NewProject"), ran)
      controller.close()
    } finally {
      backend.close()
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
