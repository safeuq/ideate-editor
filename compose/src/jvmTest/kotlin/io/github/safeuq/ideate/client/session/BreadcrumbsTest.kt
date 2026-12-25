package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.navigationBarModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.TextControlLocation
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerBreadcrumbs
import io.github.safeuq.ideate.client.testing.openDocument
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The status bar's breadcrumbs ([Breadcrumbs]) from the backend's navigation bar model. */
class BreadcrumbsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/206
   *
   * An empty answer (the commit message box has no file) keeps the crumbs already shown, as
   * IntelliJ's NavBarVmImpl does, instead of emptying the bar.
   */
  @Test
  fun anEmptyAnswerKeepsTheCrumbs() {
    lateinit var solution: Solution
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/home/demo")
      answerBreadcrumbs(solution, "demo", "Main.java")
      protocol.openDocument(solution.projectId, "/home/demo/Main.java", "class A {}\n")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    // The backend asks for new crumbs; the caret's own refresh waits on a timer.
    fakeBackend.backend { solution.navigationBarModel.updateNavBar.fire(Unit) }
    fakeBackend.settle()
    assertEquals(listOf("demo", "Main.java"), session.state.value.breadcrumbs.map { it.text })
    fakeBackend.backend {
      answerBreadcrumbs(solution)
      solution.navigationBarModel.updateNavBar.fire(Unit)
    }
    fakeBackend.settle()
    assertEquals(listOf("demo", "Main.java"), session.state.value.breadcrumbs.map { it.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/206
   *
   * While the commit message box has the focus, the crumbs are still asked for the selected file
   * tab's editor, as IntelliJ's nav bar ignores editors outside a file.
   */
  @Test
  fun theCommitBoxsFocusLeavesTheCrumbsOnTheFileTab() {
    lateinit var solution: Solution
    val asked = CopyOnWriteArrayList<ActionTimestampSetModel>()
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/home/demo")
      answerBreadcrumbs(solution, "demo", "Main.java", asked = asked)
      protocol.openDocument(solution.projectId, "/home/demo/Main.java", "class A {}\n")
      protocol.openDocument(
        solution.projectId,
        "/commit/Dummy.txt",
        "Fix\n",
        kind = TextControlLocation.Unknown,
      )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    session.focusEmbedded(session.state.value.embeddedEditors.keys.single())
    fakeBackend.settle()
    asked.clear()
    fakeBackend.backend { solution.navigationBarModel.updateNavBar.fire(Unit) }
    fakeBackend.settle()
    val request = asked.single().toString()
    assertTrue("Main.java" in request && "Dummy.txt" !in request, request)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/816
   *
   * After the last tab is closed only the project is left, as in JetBrains Client.
   */
  @Test
  fun aClosedFileLeavesTheProject() {
    lateinit var solution: Solution
    fakeBackend.backend { protocol ->
      solution = protocol.addSolution(1, "/home/demo")
      answerBreadcrumbs(solution, "demo", "Main.java")
      protocol.openDocument(solution.projectId, "/home/demo/Main.java", "class A {}\n")
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { solution.navigationBarModel.updateNavBar.fire(Unit) }
    fakeBackend.settle()
    assertEquals(listOf("demo", "Main.java"), session.state.value.shownBreadcrumbs.map { it.text })
    fakeBackend.backend { answerBreadcrumbs(solution) }
    val window = session.state.value.splitters.currentWindow
    session.closeEditors(window.paths, window.id)
    fakeBackend.settle()
    assertEquals(null, session.state.value.selectedEditor)
    assertEquals(listOf("demo"), session.state.value.shownBreadcrumbs.map { it.text })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/819
   *
   * A diff has no path: only the project is left of the tab selected before, as in JetBrains
   * Client.
   */
  @Test
  fun aDiffShowsOnlyTheProject() {
    val crumbs =
      listOf("demo", "Main.java").map { Crumb(1, it, null, canNavigate = true, inFile = false) }
    val file = SessionState(selectedEditor = "/home/demo/Main.java", breadcrumbs = crumbs)
    assertEquals(crumbs, file.shownBreadcrumbs)
    val diff = file.copy(selectedEditor = "diff:1:a", diffs = mapOf("diff:1:a" to DiffTab()))
    assertEquals(crumbs.take(1), diff.shownBreadcrumbs)
  }
}
