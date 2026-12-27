package io.github.safeuq.ideate.client.connect

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/** Android's This device page: the projects of Termux's backend in the desktop's list. */
@OptIn(ExperimentalTestApi::class)
class TermuxProjectsTest {
  private val done = mutableListOf<String>()
  private val actions =
    testConnectActions(
      openDiscovered = { done += "join ${it.project}" },
      openSaved = { done += "start ${it.project}" },
      stopTermux = { done += "stop" },
      refresh = { done += "refresh" },
    )

  private fun saved(project: String) =
    SavedConnection(
      ConnectionKind.TERMUX,
      "This device",
      "127.0.0.1",
      5990,
      "${Termux.HOME}/$project",
      "",
      "",
      "",
      null,
      1000,
    )

  private fun open(project: String?) =
    DiscoveredBackend("This device", 5990, project?.let { "${Termux.HOME}/$it" }, "")

  private val state =
    idleConnectState.copy(
      page = ConnectPage.PHONE,
      termux = TermuxAccess.READY,
      discovered = listOf(open("work/ledger")),
      history = listOf(saved("work/payment"), saved("work/ledger")),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The rows look as on the desktop: name, path below Termux's home and "Running", each with its
   * buttons, since a finger can't hover. A tap on a row opens its project.
   */
  @Test
  fun eachRowHasItsButtons() =
    showUi(
      360,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          androidx.compose.foundation.layout.Column {
            PhonePage(state, actions, ConnectStyles(testFonts, true), onOpen = {})
          }
        }
      },
    ) {
      onNodeWithText("~/work/ledger").assertIsDisplayed()
      onNodeWithText("Running").assertIsDisplayed()
      onAllNodesWithText(THIS_DEVICE).assertCountEquals(0)
      onAllNodesWithContentDescription("More").assertCountEquals(2)
      onNodeWithText("payment").performClick()
      onNodeWithText("ledger").performClick()
      onNodeWithContentDescription("Stop").performClick()
      onNodeWithContentDescription("Refresh").performClick()
      assertEquals(
        listOf(
          "start ${Termux.HOME}/work/payment",
          "join ${Termux.HOME}/work/ledger",
          "stop",
          "refresh",
        ),
        done,
      )
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/905
   *
   * The button is called Open, and the chosen folder goes the way of a tapped row: the backend's
   * status first, so one that runs already isn't started again.
   */
  @Test
  fun openGoesTheWayOfARow() {
    var choosing = false
    showUi(
      360,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          androidx.compose.foundation.layout.Column {
            PhonePage(state, actions, ConnectStyles(testFonts, true), onOpen = { choosing = true })
          }
        }
      },
    ) {
      onAllNodesWithText("New Project").assertCountEquals(0)
      onNodeWithText("Open").performClick()
      assertEquals(true, choosing)
    }
    val asked = mutableListOf<List<String>>()
    val termux =
      object : Termux {
        override val isInstalled = true
        override val hasPermission = true

        override fun requestPermission() = error("Not expected")

        override fun run(arguments: List<String>, onResult: (Result<Termux.Result>) -> Unit) {
          asked += arguments
        }

        override fun listFolders(
          path: String,
          onResult: (Result<List<Termux.Folder>>) -> Unit,
        ) = error("Not expected")

        override fun readDetails(
          paths: List<String>,
          onResult: (Result<Map<String, ProjectDetails>>) -> Unit,
        ) = Unit
      }
    val controller = testConnectController(termux = termux)
    asked.clear() // the page's own refresh
    controller.actions.openFolder("${Termux.HOME}/work/ledger")
    assertEquals(listOf(listOf("status", "--json")), asked)
    controller.close()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Open projects come first and only once. One that was never saved can't be removed, a backend
   * without a project shows its port, and projects of the same name show their paths.
   */
  @Test
  fun openProjectsComeFirst() {
    val items =
      termuxProjectItems(
        state.copy(
          discovered = listOf(open("work/ledger"), open(null)),
          history = listOf(saved("work/payment"), saved("old/payment"), saved("work/ledger")),
        ),
        "",
        actions,
      )
    assertEquals(
      listOf(
        "ledger",
        "port 5990",
        "${Termux.HOME}/work/payment",
        "${Termux.HOME}/old/payment",
      ),
      items.map { it.name },
    )
    assertEquals(listOf(true, true, false, false), items.map { it.running })
    assertEquals(listOf(false, true, false, false), items.map { it.onRemove == null })
    assertEquals(
      listOf("~/old/payment"),
      termuxProjectItems(state.copy(history = listOf(saved("old/payment"))), "old", actions).map {
        it.location
      },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The real script, run by the system `sh` as Termux runs it with its own, and the desktop's
   * reading say the same about each project, whatever characters its path holds.
   */
  @Test
  fun theScriptReadsWhatTheDesktopReads() {
    // Not in the build folder: that is in Ideate's own repository, whose branch would be found.
    val work = Files.createTempDirectory(Path.of("/tmp"), "projects").toFile()
    try {
      fun file(path: String, text: String) =
        work.resolve(path).apply { parentFile.mkdirs() }.writeText(text)
      val odd = "a b'\"\$HOME `x`\nnew \\n"
      file("$odd/.git/HEAD", "ref: refs/heads/feature/x\n")
      file("$odd/.idea/.name", "My \"%s\" \$X\\n\nsecond line\n")
      file("payment/.git/HEAD", "ref: refs/heads/main\n")
      file("payment/api/build.gradle", "")
      file("payment/.git/worktrees/fix/HEAD", "ref: refs/heads/fix\n")
      file("absolute/.git", "gitdir: ${work.path}/payment/.git/worktrees/fix\n")
      file("relative/.git", "gitdir: ../payment/.git/worktrees/fix\n")
      file("commit/.git/HEAD", "9bba4a0c1d2e3f405162738495a6b7c8d9e0f112\n")
      file("reftable/.git/HEAD", "ref: refs/heads/.invalid\n")
      file("broken/.git", "nothing git knows")
      file("plain/notes.txt", "")
      val projects =
        listOf(odd, "payment", "payment/api", "absolute", "relative", "commit", "reftable") +
          listOf("broken", "plain")
      val paths = projects.map { work.resolve(it).path } + "${work.path}/gone"
      val process =
        ProcessBuilder(listOf("/bin/sh", "-c", Termux.READ_DETAILS, "sh") + paths).start()
      val details = Termux.parseDetails(paths, process.inputStream.bufferedReader().readText())
      for (path in paths.dropLast(1)) assertEquals(
        readProjectDetails(path),
        details[path] ?: ProjectDetails(),
        path,
      )
      assertEquals("feature/x", details[paths.first()]?.branch)
      assertEquals(null, details[paths.last()])
    } finally {
      work.deleteRecursively()
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Termux cuts the start off a long output without saying so: then nothing of it is used.
   */
  @Test
  fun cutOutputIsNotUsed() {
    val output = "start\n1/head/ref: refs/heads/main\nend\n"
    val paths = listOf("/one", "/two")
    assertEquals(
      mapOf("/two" to ProjectDetails(branch = "main")),
      Termux.parseDetails(paths, output),
    )
    for (cut in
      listOf(output.drop(3), output.drop(6), output.dropLast(4), "", "start\n")) assertEquals(
      emptyMap(),
      Termux.parseDetails(paths, cut),
      cut,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * A row shows the project's own name and its branch once they are read.
   */
  @Test
  fun namesAndBranchesFollow() {
    val details = ProjectDetails(name = "General Ledger", branch = "main")
    val items =
      termuxProjectItems(
        state.copy(termuxDetails = mapOf("${Termux.HOME}/work/ledger" to details)),
        "",
        actions,
      )
    assertEquals(
      listOf("General Ledger" to "main", "payment" to null),
      items.map { it.name to it.branch },
    )
  }
}
