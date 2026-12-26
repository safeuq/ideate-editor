package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import io.github.safeuq.ideate.client.ssh.HostProjects
import io.github.safeuq.ideate.client.ssh.HostStatus
import io.github.safeuq.ideate.client.ssh.InstalledIde
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.RemoteHost
import io.github.safeuq.ideate.client.testing.MemorySecrets
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Open on the This device page: a folder that isn't in the list, or one that is. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class OpenOnThisDeviceTest {
  private val idea = ide("/Applications/IntelliJ IDEA.app/Contents", "IntelliJ IDEA")
  private val pyCharm = ide("/Applications/PyCharm.app/Contents", "PyCharm")
  private val listed = RecentProject("/Users/me/work/alpha", pyCharm.idePath, 1000, true)

  private fun ide(path: String, name: String) =
    InstalledIde(path, null, "IU", "263.7307.200", "2026.3", name)

  /** `idePath projectPath` of each project the page asked a backend for. */
  private val opened = CopyOnWriteArrayList<String>()

  /** This computer with [ides]; every project already runs, so that nothing is started. */
  private fun thisComputer(ides: List<InstalledIde>) =
    java.lang.reflect.Proxy.newProxyInstance(
      RemoteHost::class.java.classLoader,
      arrayOf(RemoteHost::class.java),
    ) { _, method, arguments ->
      when (method.name) {
        "projectsAndIdes" -> HostProjects(listOf(listed), ides)
        "installedIdes" -> ides
        "home" -> "/Users/me"
        "listFolders" -> emptyList<Any>()
        "status" -> {
          val (idePath, projectPath) = arguments.map { it as String }
          opened += "$idePath $projectPath"
          val link = "tcp://127.0.0.1:5990#jt=token&fp=AB"
          val project = HostStatus.Project(projectPath, link, false)
          HostStatus(1, idePath, true, false, link, listOf(project))
        }
        else -> error("Not expected: ${method.name}")
      }
    } as RemoteHost

  private fun withController(vararg ides: InstalledIde, check: (SshController) -> Unit) {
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
          localHost = { thisComputer(ides.toList()) },
          projectDetails = { ProjectDetails() },
        ),
        connect = { _, _, _, _ -> },
      )
    try {
      controller.refresh()
      waitUntil { controller.state.local?.phase == SshHostView.Phase.READY }
      controller.actions.newProjectOn(localEntry)
      waitUntil { controller.state.dialog != null }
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

  private fun overlays(controller: SshController, check: ComposeUiTest.() -> Unit) =
    showUi(
      600,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          SshOverlays(controller.state, controller.actions, testFonts)
        }
      },
      check,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/905
   *
   * The button opens a folder, so it is called Open, as on IntelliJ's welcome screen.
   */
  @Test
  fun theButtonIsCalledOpen() {
    val asked = mutableListOf<String>()
    val view = SshHostView(localEntry, SshHostView.Phase.READY, home = "/Users/me")
    showUi(
      500,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column {
            LocalPage(
              view,
              emptyMap(),
              sshActions(newProjectOn = { asked += it.id }),
              ConnectStyles(testFonts, false),
            )
          }
        }
      },
    ) {
      onAllNodesWithText("New Project").assertCountEquals(0)
      onNodeWithText("Open").performClick()
      assertEquals(listOf(LOCAL_HOST_ID), asked)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/905
   *
   * With one IDE there is nothing to choose but the folder.
   */
  @Test
  fun withOneIdeOnlyTheFolderIsAskedFor() =
    withController(idea) { controller ->
      overlays(controller) {
        onNodeWithText("Select Project Folder").assertExists()
        onAllNodesWithText("Choose IDE and Project").assertCountEquals(0)
        onNode(hasSetTextAction()).performTextReplacement("/Users/me/work/beta")
        onNodeWithText("OK").performClick()
        waitUntil { opened.isNotEmpty() }
        assertEquals("${idea.idePath} /Users/me/work/beta", opened.first())
        assertNull(controller.state.dialog)
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/905
   *
   * A path that can't be opened keeps the chooser open and says why; Cancel closes it.
   */
  @Test
  fun aRefusedPathKeepsTheFolderChooser() =
    withController(idea) { controller ->
      controller.actions.projectPathChanged("work/beta")
      controller.actions.startAndConnect()
      overlays(controller) {
        // The chooser, and the message above it with the chooser's title.
        onAllNodesWithText("Select Project Folder").assertCountEquals(2)
        onNodeWithText(controller.dialog().error!!).assertExists()
      }
      controller.actions.dialogErrorClosed()
      overlays(controller) { onNodeWithText("Cancel").performClick() }
      assertNull(controller.state.dialog)
      assertEquals(emptyList(), opened)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/905
   *
   * With several IDEs the IDE is chosen first, with none the dialog says so, both as before.
   */
  @Test
  fun withNoneOrSeveralIdesChooseIdeAndProjectShows() {
    withController(idea, pyCharm) { controller ->
      assertNull(controller.dialog().error)
      overlays(controller) { onNodeWithText("Choose IDE and Project").assertExists() }
    }
    withController { controller ->
      assertEquals(false, controller.dialog().error.isNullOrEmpty())
      overlays(controller) {
        onAllNodesWithText("Choose IDE and Project").assertCountEquals(2)
        onNodeWithText(controller.dialog().error!!).assertExists()
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/905
   *
   * A folder that is in the list opens as a click on its row would: with the row's IDE and the
   * row's path, although a slash was typed after it.
   */
  @Test
  fun aListedFolderOpensAsItsRow() =
    withController(idea, pyCharm) { controller ->
      assertEquals(idea, controller.dialog().ide)
      controller.actions.projectPathChanged("/Users/me/work/alpha/")
      assertEquals(pyCharm, controller.dialog().ide)
      controller.actions.startAndConnect()
      waitUntil { opened.isNotEmpty() }
      assertEquals("${pyCharm.idePath} /Users/me/work/alpha", opened.first())
    }

  private fun SshController.dialog() = state.dialog as SshDialog.ChooseIde
}
